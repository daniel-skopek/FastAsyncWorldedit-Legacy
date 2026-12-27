package com.boydti.fawe.object.clipboard;

import com.boydti.fawe.config.Settings;
import com.boydti.fawe.util.ReflectionUtils;
import com.sk89q.jnbt.CompoundTag;
import com.sk89q.jnbt.ListTag;
import com.sk89q.jnbt.Tag;
import com.sk89q.worldedit.entity.BaseEntity;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.util.auth.Subject;
import java.util.Map;

/**
 * Removes the commands of command blocks / minecarts and the settings of mob spawners. Everything else is kept.
 */
public class ClipboardNBTFilter {
    public static final String BYPASS = "fawe.bypass.nbt";

    private static final String[] BLOCKED = {
            "Command",
            "EntityId", "SpawnData", "SpawnPotentials", "SpawnCount", "SpawnRange", "Delay", "MinSpawnDelay", "MaxSpawnDelay", "MaxNearbyEntities", "RequiredPlayerRange",
    };
    // Entities (or tiles) inside another entity
    private static final String[] NESTED = {"Riding", "Passengers", "TileEntityData"};

    private ClipboardNBTFilter() {}

    /**
     * @return true if the schematics which the actor loads must be filtered
     */
    public static boolean isFiltered(Subject actor) {
        return Settings.IMP.CLIPBOARD.FILTER_NBT && !actor.hasPermission(BYPASS);
    }

    public static void filter(Clipboard clipboard) {
        if (clipboard instanceof BlockArrayClipboard) {
            for (CompoundTag tile : ((BlockArrayClipboard) clipboard).IMP.getTileEntities()) {
                filter(tile);
            }
        }
        for (Entity entity : clipboard.getEntities()) {
            BaseEntity state = entity.getState();
            if (state != null) filter(state.getNbtData());
        }
    }

    private static void filter(Tag tag) {
        if (tag instanceof ListTag) {
            for (Object child : ((ListTag) tag).getValue()) filter((Tag) child);
        } else if (tag instanceof CompoundTag) {
            Map<String, Tag> map = ReflectionUtils.getMap(((CompoundTag) tag).getValue());
            for (String key : BLOCKED) {
                if (map.containsKey(key)) map.remove(key);
            }
            for (String key : NESTED) filter(map.get(key));
        }
    }
}
