package com.boydti.fawe.util;

import com.sk89q.worldedit.util.command.parametric.AParametricCallable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLConnection;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;

/**
 * Opens URLs which are provided by players<br>
 *  - Any public http/https host is allowed, the internal network isn't<br>
 *  - The time and size of the download is limited
 */
public class RemoteUtil {
    public static final long MAX_IMAGE_BYTES = 32L << 20;
    public static final long MAX_SCHEMATIC_BYTES = 256L << 20;

    private static final int MAX_REDIRECTS = 5;
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final long MAX_DOWNLOAD_SECONDS = 60;

    /**
     * Open a URL
     *
     * @param url
     * @param maxBytes The maximum number of bytes which can be read
     * @param trusted  URLs from the config: Their host (and port) can be an internal one
     * @return the stream, reading more than the limit throws an IOException
     * @throws IOException
     */
    public static InputStream openStream(URL url, long maxBytes, String... trusted) throws IOException {
        if (AParametricCallable.isSuggesting()) {
            throw new IOException("Not loading " + url + " for a suggestion");
        }
        long start = System.nanoTime();
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            String protocol = url.getProtocol();
            if (!protocol.equalsIgnoreCase("http") && !protocol.equalsIgnoreCase("https")) {
                throw new IOException("Only http and https links are allowed!");
            }
            if (!isTrusted(url, trusted)) {
                checkPublic(url.getHost());
            }
            URLConnection urlConnection = url.openConnection();
            if (!(urlConnection instanceof HttpURLConnection)) {
                throw new IOException("Only http and https links are allowed!");
            }
            HttpURLConnection connection = (HttpURLConnection) urlConnection;
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            boolean success = false;
            try {
                switch (connection.getResponseCode()) {
                    case 301:
                    case 302:
                    case 303:
                    case 307:
                    case 308: {
                        String location = connection.getHeaderField("Location");
                        if (location == null) {
                            throw new IOException("Invalid redirect: " + url);
                        }
                        url = new URL(url, location);
                        continue;
                    }
                }
                if (connection.getContentLengthLong() > maxBytes) {
                    throw new IOException("The file is too large (max " + (maxBytes >> 20) + "MB)");
                }
                InputStream stream = new LimitedStream(connection.getInputStream(), maxBytes, start);
                success = true;
                return stream;
            } finally {
                if (!success) connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static boolean isTrusted(URL url, String[] trusted) {
        for (String other : trusted) {
            try {
                URL otherUrl = new URL(other);
                if (url.getProtocol().equalsIgnoreCase(otherUrl.getProtocol()) && url.getHost().equalsIgnoreCase(otherUrl.getHost()) && getPort(url) == getPort(otherUrl)) {
                    return true;
                }
            } catch (IOException ignore) {}
        }
        return false;
    }

    private static int getPort(URL url) {
        return url.getPort() == -1 ? url.getDefaultPort() : url.getPort();
    }

    private static void checkPublic(String host) throws IOException {
        if (host == null || host.isEmpty()) {
            throw new IOException("Invalid host");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IOException("Unknown host: " + host);
        }
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw new IOException("This host is not allowed: " + host);
            }
        }
    }

    /**
     * If an address belongs to the public internet
     *
     * @param address
     * @return false for loopback, private, link local, multicast and reserved addresses
     */
    public static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] ip = address.getAddress();
        if (address instanceof Inet4Address) {
            return isPublic4(ip, 0);
        }
        if (!(address instanceof Inet6Address)) {
            return false;
        }
        if ((ip[0] & 0xFE) == 0xFC) { // Unique local
            return false;
        }
        if (ip[0] == 0x20 && ip[1] == 0x02) { // 6to4
            return isPublic4(ip, 2);
        }
        if (ip[0] == 0x20 && ip[1] == 0x01 && ip[2] == 0 && ip[3] == 0) { // Teredo
            return false;
        }
        if (ip[0] == 0 && ip[1] == 0x64 && (ip[2] & 0xFF) == 0xFF && (ip[3] & 0xFF) == 0x9B) { // NAT64
            return ip[4] == 0 && ip[5] == 0 && isPublic4(ip, 12);
        }
        // Only 2000::/3 is assigned, the rest includes the IPv4 compatible addresses
        return (ip[0] & 0xE0) == 0x20;
    }

    private static boolean isPublic4(byte[] ip, int offset) {
        int a = ip[offset] & 0xFF;
        int b = ip[offset + 1] & 0xFF;
        int c = ip[offset + 2] & 0xFF;
        if (a == 0 || a == 10 || a == 127 || a >= 224) return false; // This network, private, loopback, multicast + reserved
        if (a == 100 && b >= 64 && b < 128) return false; // Carrier grade NAT
        if (a == 169 && b == 254) return false; // Link local
        if (a == 172 && b >= 16 && b < 32) return false; // Private
        if (a == 192 && (b == 168 || b == 0 && c == 0)) return false; // Private, protocol assignments
        if (a == 198 && (b == 18 || b == 19)) return false; // Benchmarking
        return true;
    }

    private static class LimitedStream extends FilterInputStream {
        private final long start;
        private long remaining;

        private LimitedStream(InputStream in, long maxBytes, long start) {
            super(in);
            this.remaining = maxBytes;
            this.start = start;
        }

        private int count(int read) throws IOException {
            if (read > 0 && (remaining -= read) < 0) {
                throw new IOException("The file is too large");
            }
            if (System.nanoTime() - start > TimeUnit.SECONDS.toNanos(MAX_DOWNLOAD_SECONDS)) {
                throw new IOException("The download took too long");
            }
            return read;
        }

        @Override
        public int read() throws IOException {
            int value = in.read();
            count(value == -1 ? 0 : 1);
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            return count(in.read(b, off, len));
        }

        @Override
        public long skip(long n) throws IOException {
            long skipped = in.skip(Math.min(n, Integer.MAX_VALUE));
            count((int) skipped);
            return skipped;
        }

        @Override
        public boolean markSupported() {
            return false;
        }
    }
}
