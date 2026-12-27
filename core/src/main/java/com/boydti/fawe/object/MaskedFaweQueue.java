package com.boydti.fawe.object;

import com.boydti.fawe.object.visitor.FaweChunkVisitor;
import com.boydti.fawe.FaweCache;
import com.boydti.fawe.util.MathMan;
import com.sk89q.jnbt.Tag;
import com.sk89q.jnbt.ListTag;
import java.util.concurrent.atomic.LongAdder;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.boydti.fawe.object.extent.FaweRegionExtent;
import com.boydti.fawe.object.extent.MultiRegionExtent;
import com.boydti.fawe.object.extent.SingleRegionExtent;
import com.boydti.fawe.object.queue.DelegateFaweQueue;
import com.sk89q.jnbt.CompoundTag;
import com.sk89q.worldedit.Vector;
import com.sk89q.worldedit.Vector2D;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.blocks.BaseBlock;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.biome.BaseBiome;

public class MaskedFaweQueue extends DelegateFaweQueue {
    private final LongAdder allowed = new LongAdder();
    private final LongAdder denied = new LongAdder();
    private FaweRegionExtent region;

    public MaskedFaweQueue(FaweQueue parent, Region[] mask) {
        super(parent);
        setMask(mask);
    }

    public void setMask(Region[] mask) {
        switch (mask.length) {
            case 0: // Nothing is allowed
                region = null;
                break;
            case 1:
                region = new SingleRegionExtent(this, FaweLimit.MAX.copy(), mask[0]);
                break;
            default:
                region = new MultiRegionExtent(this, FaweLimit.MAX.copy(), mask);
                break;
        }
    }

    /**
     * If changes at a position are allowed by the mask
     */
    public boolean contains(int x, int y, int z) {
        return region != null && region.contains(x, y, z);
    }

    /**
     * @return The number of changes which were allowed by the mask
     */
    public long getAllowedCount() {
        return allowed.sum();
    }

    /**
     * @return The number of changes which were ignored, as the mask didn't allow them
     */
    public long getDeniedCount() {
        return denied.sum();
    }

    private boolean test(boolean contains) {
        (contains ? allowed : denied).increment();
        return contains;
    }

    /**
     * Test and count a change
     */
    public boolean test(int x, int y, int z) {
        return test(contains(x, y, z));
    }

    private boolean test(int x, int z) {
        return test(region != null && region.contains(x, z));
    }

    @Override
    public void removeEntity(int x, int y, int z, UUID uuid) {
        if (test(x, y, z)) {
            super.removeEntity(x, y, z, uuid);
        }
    }

    @Override
    public void setChunk(FaweChunk chunk) {
        int bx = chunk.getX() << 4;
        int bz = chunk.getZ() << 4;
        chunk.forEachQueuedBlock(new FaweChunkVisitor() {
            @Override
            public void run(int localX, int y, int localZ, int combined) {
                setBlock(bx + localX, y, bz + localZ, FaweCache.getId(combined), FaweCache.getData(combined));
            }
        });
        Map<Short, CompoundTag> tiles = chunk.getTiles();
        for (Map.Entry<Short, CompoundTag> entry : tiles.entrySet()) {
            short blockHash = entry.getKey();
            setTile(bx + (blockHash >> 12 & 0xF), blockHash & 0xFF, bz + (blockHash >> 8 & 0xF), entry.getValue());
        }
        Set<CompoundTag> entities = chunk.getEntities();
        for (CompoundTag tag : entities) {
            Tag posTag = tag.getValue().get("Pos");
            if (posTag instanceof ListTag) {
                ListTag pos = (ListTag) posTag;
                setEntity(MathMan.roundInt(pos.getDouble(0)), MathMan.roundInt(pos.getDouble(1)), MathMan.roundInt(pos.getDouble(2)), tag);
            }
        }
        Set<UUID> removes = chunk.getEntityRemoves();
        for (UUID uuid : removes) { // The position is unknown
            if (test(contains(bx, 0, bz) && contains(bx + 15, 0, bz) && contains(bx, 0, bz + 15) && contains(bx + 15, 255, bz + 15))) {
                super.removeEntity(bx, 0, bz, uuid);
            }
        }
        byte[] biomes = chunk.getBiomeArray();
        if (biomes != null) {
            for (int i = 0; i < biomes.length; i++) {
                byte biome = biomes[i];
                if (biome != 0) { // -1 is used for the biome 0
                    setBiome(bx + (i & 15), bz + (i >> 4), new BaseBiome(biome == -1 ? 0 : biome & 0xFF));
                }
            }
        }
    }

    @Override
    public void setTile(int x, int y, int z, CompoundTag tag) {
        if (test(x, y, z)) {
            super.setTile(x, y, z, tag);
        }
    }

    @Override
    public void setEntity(int x, int y, int z, CompoundTag tag) {
        if (test(x, y, z)) {
            super.setEntity(x, y, z, tag);
        }
    }

    @Override
    public boolean setBlock(int x, int y, int z, int id, int data) {
        if (test(x, y, z)) {
            return super.setBlock(x, y, z, id, data);
        }
        return false;
    }

    @Override
    public boolean setBlock(int x, int y, int z, int id, int data, CompoundTag nbt) {
        if (test(x, y, z)) {
            return super.setBlock(x, y, z, id, data, nbt);
        }
        return false;
    }

    @Override
    public boolean setBlock(Vector position, BaseBlock block) throws WorldEditException {
        if (test(position.getBlockX(), position.getBlockY(), position.getBlockZ())) {
            return super.setBlock(position, block);
        }
        return false;
    }

    @Override
    public boolean setBlock(int x, int y, int z, BaseBlock block) throws WorldEditException {
        if (test(x, y, z)) {
            return super.setBlock(x, y, z, block);
        }
        return false;
    }

    @Override
    public boolean setBlock(int x, int y, int z, int id) {
        if (test(x, y, z)) {
            return super.setBlock(x, y, z, id);
        }
        return false;
    }

    @Override
    public boolean setBiome(Vector2D position, BaseBiome biome) {
        if (test(position.getBlockX(), position.getBlockZ())) {
            return super.setBiome(position, biome);
        }
        return false;
    }

    @Override
    public boolean setBiome(int x, int z, BaseBiome biome) {
        if (test(x, z)) {
            return super.setBiome(x, z, biome);
        }
        return false;
    }
}
