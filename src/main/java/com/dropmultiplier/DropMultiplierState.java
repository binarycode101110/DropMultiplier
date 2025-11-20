package com.dropmultiplier;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.world.World;

public class DropMultiplierState extends PersistentState {
    public enum ActiveMode {
        LEVELS("levels", "Earn another double every 5 experience levels."),
        ADVANCEMENTS("advancements", "Complete any advancement to double drops."),
        BELLS("bells", "Ring a bell to celebrate and double your drops.");

        private final String id;
        private final String description;

        ActiveMode(String id, String description) {
            this.id = id;
            this.description = description;
        }

        public String id() {
            return id;
        }

        public String description() {
            return description;
        }

        public static ActiveMode byId(String id) {
            for (ActiveMode mode : values()) {
                if (mode.id.equalsIgnoreCase(id)) {
                    return mode;
                }
            }
            return LEVELS;
        }
    }

    private int multiplier = 1;
    private ActiveMode activeMode = ActiveMode.LEVELS;

    public static DropMultiplierState get(MinecraftServer server) {
        PersistentStateManager manager = server.getWorld(World.OVERWORLD).getPersistentStateManager();
        return manager.getOrCreate(DropMultiplierState::fromNbt, DropMultiplierState::new, DropMultiplierMod.MOD_ID);
    }

    public static DropMultiplierState fromNbt(NbtCompound nbt) {
        DropMultiplierState state = new DropMultiplierState();
        if (nbt.contains("Multiplier")) {
            state.multiplier = Math.max(1, nbt.getInt("Multiplier"));
        }
        if (nbt.contains("ActiveMode")) {
            state.activeMode = ActiveMode.byId(nbt.getString("ActiveMode"));
        }
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putInt("Multiplier", multiplier);
        nbt.putString("ActiveMode", activeMode.id());
        return nbt;
    }

    public int getMultiplier() {
        return multiplier;
    }

    public ActiveMode getActiveMode() {
        return activeMode;
    }

    public void setActiveMode(ActiveMode activeMode) {
        this.activeMode = activeMode;
        markDirty();
    }

    public int doubleMultiplier() {
        multiplier = Math.max(1, multiplier) * 2;
        markDirty();
        return multiplier;
    }
}
