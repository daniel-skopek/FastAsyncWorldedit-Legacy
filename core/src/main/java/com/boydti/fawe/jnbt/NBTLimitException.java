package com.boydti.fawe.jnbt;

import java.io.IOException;

/**
 * Thrown if NBT is nested too deep, or if it needs too much memory
 */
public class NBTLimitException extends IOException {
    public NBTLimitException(String message) {
        super(message);
    }
}
