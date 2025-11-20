package com.dropmultiplier;

import com.dropmultiplier.DropMultiplierState.ActiveMode;
import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.advancement.v1.PlayerAdvancementDoneCallback;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.BellBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.command.CommandRegistryAccess;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DropMultiplierMod implements ModInitializer {
    public static final String MOD_ID = "dropmultiplier";

    private final Map<UUID, Integer> levelMilestones = new HashMap<>();

    @Override
    public void onInitialize() {
        PlayerBlockBreakEvents.AFTER.register(this::handleBlockBreak);
        PlayerAdvancementDoneCallback.EVENT.register((player, advancement) -> onAdvancement(player));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer(), server));
        ServerTickEvents.END_WORLD_TICK.register(world -> world.getPlayers().forEach(this::onPlayerTick));
        UseBlockCallback.EVENT.register(this::onUseBlock);

        CommandRegistrationCallback.EVENT.register(this::registerCommands);
        ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStart);
    }

    private void onServerStart(MinecraftServer server) {
        DropMultiplierState.get(server);
    }

    private void handleBlockBreak(World world, net.minecraft.entity.player.PlayerEntity player, BlockPos pos, BlockState state, BlockEntity blockEntity) {
        if (world.isClient || !(world instanceof ServerWorld serverWorld)) {
            return;
        }

        DropMultiplierState stateData = DropMultiplierState.get(serverWorld.getServer());
        int multiplier = stateData.getMultiplier();
        if (multiplier <= 1) {
            return;
        }

        List<net.minecraft.item.ItemStack> drops = Block.getDroppedStacks(state, serverWorld, pos, blockEntity, player, player.getMainHandStack());
        int extra = multiplier - 1;
        for (net.minecraft.item.ItemStack stack : drops) {
            if (!stack.isEmpty()) {
                net.minecraft.item.ItemStack extraStack = stack.copy();
                extraStack.setCount(stack.getCount() * extra);
                Block.dropStack(serverWorld, pos, extraStack);
            }
        }
    }

    private void onAdvancement(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        DropMultiplierState state = DropMultiplierState.get(server);
        if (state.getActiveMode() == ActiveMode.ADVANCEMENTS) {
            int newValue = state.doubleMultiplier();
            player.sendMessage(Text.literal("Drop multiplier doubled to " + newValue + "x for completing an advancement!"), false);
        }
    }

    private void onJoin(ServerPlayerEntity player, MinecraftServer server) {
        player.sendMessage(Text.literal("Drops Multiplier Loaded! Type /dropsmultiplier To Open The Menu.").formatted(Formatting.AQUA), false);
        levelMilestones.put(player.getUuid(), Math.max(0, player.experienceLevel / 5));
    }

    private void onPlayerTick(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        DropMultiplierState state = DropMultiplierState.get(server);
        if (state.getActiveMode() != ActiveMode.LEVELS) {
            levelMilestones.put(player.getUuid(), player.experienceLevel / 5);
            return;
        }

        int milestone = player.experienceLevel / 5;
        int previous = levelMilestones.getOrDefault(player.getUuid(), milestone);
        if (milestone > previous && player.experienceLevel >= 5) {
            int newValue = state.doubleMultiplier();
            player.sendMessage(Text.literal("Level milestone reached! Drop multiplier is now " + newValue + "x."), true);
        }
        levelMilestones.put(player.getUuid(), milestone);
    }

    private ActionResult onUseBlock(net.minecraft.entity.player.PlayerEntity player, World world, Hand hand, BlockHitResult hitResult) {
        if (world.isClient || !(player instanceof ServerPlayerEntity serverPlayer)) {
            return ActionResult.PASS;
        }

        BlockState state = world.getBlockState(hitResult.getBlockPos());
        if (!(state.getBlock() instanceof BellBlock)) {
            return ActionResult.PASS;
        }

        DropMultiplierState data = DropMultiplierState.get(serverPlayer.getServer());
        if (data.getActiveMode() == ActiveMode.BELLS) {
            int newValue = data.doubleMultiplier();
            serverPlayer.sendMessage(Text.literal("The bell tolls! Drop multiplier bumped to " + newValue + "x."), true);
        }
        return ActionResult.PASS;
    }

    private void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher, CommandRegistryAccess registryAccess, CommandManager.RegistrationEnvironment environment) {
        dispatcher.register(CommandManager.literal("dropsmultiplier")
                .executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    if (player != null) {
                        sendMainMenu(player);
                    }
                    return 1;
                })
                .then(CommandManager.literal("levels").executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    if (player != null) {
                        sendModeDetail(player, ActiveMode.LEVELS);
                    }
                    return 1;
                }))
                .then(CommandManager.literal("advancements").executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    if (player != null) {
                        sendModeDetail(player, ActiveMode.ADVANCEMENTS);
                    }
                    return 1;
                }))
                .then(CommandManager.literal("bells").executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    if (player != null) {
                        sendModeDetail(player, ActiveMode.BELLS);
                    }
                    return 1;
                }))
                .then(CommandManager.literal("start")
                        .then(CommandManager.literal("levels").executes(ctx -> setMode(ctx.getSource(), ActiveMode.LEVELS)))
                        .then(CommandManager.literal("advancements").executes(ctx -> setMode(ctx.getSource(), ActiveMode.ADVANCEMENTS)))
                        .then(CommandManager.literal("bells").executes(ctx -> setMode(ctx.getSource(), ActiveMode.BELLS))
                        ))
        );
    }

    private int setMode(ServerCommandSource source, ActiveMode mode) {
        ServerPlayerEntity player = source.getPlayer();
        MinecraftServer server = source.getServer();
        if (player == null || server == null) {
            return 0;
        }

        DropMultiplierState state = DropMultiplierState.get(server);
        state.setActiveMode(mode);
        if (mode == ActiveMode.LEVELS) {
            levelMilestones.put(player.getUuid(), player.experienceLevel / 5);
        }
        player.sendMessage(Text.literal("Drop multiplier progression set to " + mode.id() + "."), false);
        return 1;
    }

    private void sendMainMenu(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server == null) return;

        DropMultiplierState state = DropMultiplierState.get(server);
        player.sendMessage(Text.literal("=== Drops Multiplier Menu ===").formatted(Formatting.GOLD), false);
        player.sendMessage(Text.literal("Current Multiplier: " + state.getMultiplier() + "x"), false);
        player.sendMessage(Text.literal("Active Progression: " + state.getActiveMode().id()), false);

        player.sendMessage(buildOption("Levels", "Double every 5 XP levels.", "/dropsmultiplier levels", Formatting.GREEN), false);
        player.sendMessage(buildOption("Advancements", "Every advancement doubles drops.", "/dropsmultiplier advancements", Formatting.AQUA), false);
        player.sendMessage(buildOption("Bells", "Ring bells to double drops.", "/dropsmultiplier bells", Formatting.GOLD), false);
    }

    private void sendModeDetail(ServerPlayerEntity player, ActiveMode mode) {
        player.sendMessage(Text.literal("--- " + capitalize(mode.id()) + " Mode ---").formatted(Formatting.YELLOW), false);
        player.sendMessage(Text.literal(mode.description()), false);
        if (mode == ActiveMode.LEVELS) {
            player.sendMessage(Text.literal("Earn a boost every time you reach a new 5-level milestone."), false);
        }
        player.sendMessage(buildButton("[Back]", "/dropsmultiplier", Formatting.GRAY), false);
        player.sendMessage(buildButton("[Start]", "/dropsmultiplier start " + mode.id(), Formatting.GREEN), false);
    }

    private Text buildOption(String label, String hover, String command, Formatting color) {
        return Text.literal("[" + label + "]")
                .styled(style -> style.withColor(color)
                        .withBold(true)
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hover)))
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private Text buildButton(String label, String command, Formatting color) {
        return Text.literal(label)
                .styled(style -> style.withColor(color)
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Click to run " + command)))
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private String capitalize(String id) {
        if (id.isEmpty()) return id;
        return id.substring(0, 1).toUpperCase() + id.substring(1);
    }
}
