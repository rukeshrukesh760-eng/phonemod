package com.phonemod;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server side phone logic: calls and texts, all done with /phone commands. */
public final class PhoneCalls {
    private static final long RING_TICKS = 600; // 30 seconds

    private record Ring(UUID caller, UUID callee, long startTick) {}

    private static final List<Ring> rings = new ArrayList<>();
    private static final Map<UUID, UUID> active = new HashMap<>();
    private static long tickCounter = 0;

    private PhoneCalls() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("phone")
                        .then(Commands.literal("call")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> call(
                                                ctx.getSource().getPlayerOrException(),
                                                EntityArgument.getPlayer(ctx, "player")))))
                        .then(Commands.literal("answer")
                                .executes(ctx -> answer(
                                        ctx.getSource().getPlayerOrException(),
                                        ctx.getSource().getServer())))
                        .then(Commands.literal("decline")
                                .executes(ctx -> decline(
                                        ctx.getSource().getPlayerOrException(),
                                        ctx.getSource().getServer())))
                        .then(Commands.literal("hangup")
                                .executes(ctx -> hangup(
                                        ctx.getSource().getPlayerOrException(),
                                        ctx.getSource().getServer())))
                        .then(Commands.literal("text")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                                .executes(ctx -> text(
                                                        ctx.getSource().getPlayerOrException(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        StringArgumentType.getString(ctx, "message"))))))));

        ServerTickEvents.END_SERVER_TICK.register(PhoneCalls::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                endAll(handler.getPlayer().getUUID(), server));
    }

    // ---------- helpers ----------

    private static String name(ServerPlayer p) {
        return p.getName().getString();
    }

    private static MutableComponent tag() {
        return Component.literal("[Phone] ").withStyle(ChatFormatting.AQUA);
    }

    private static void info(ServerPlayer p, String text) {
        p.sendSystemMessage(tag().append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void error(ServerPlayer p, String text) {
        p.sendSystemMessage(tag().append(Component.literal(text).withStyle(ChatFormatting.RED)));
    }

    private static MutableComponent button(String label, ChatFormatting color, String command) {
        return Component.literal(" [" + label + "]")
                .withStyle(s -> s.withColor(color).withClickEvent(new ClickEvent.RunCommand(command)));
    }

    private static boolean busy(UUID id) {
        if (active.containsKey(id)) return true;
        for (Ring r : rings) {
            if (r.caller().equals(id) || r.callee().equals(id)) return true;
        }
        return false;
    }

    private static void ding(ServerPlayer p, float pitch) {
        p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 1.0F, pitch);
    }

    // ---------- commands ----------

    private static int call(ServerPlayer caller, ServerPlayer callee) {
        if (caller.getUUID().equals(callee.getUUID())) {
            error(caller, "You can't call yourself.");
            return 0;
        }
        if (busy(caller.getUUID())) {
            error(caller, "You're already in a call or ringing someone. Use /phone hangup first.");
            return 0;
        }
        if (busy(callee.getUUID())) {
            error(caller, name(callee) + " is busy right now.");
            return 0;
        }

        rings.add(new Ring(caller.getUUID(), callee.getUUID(), tickCounter));
        info(caller, "Calling " + name(callee) + "...");
        callee.sendSystemMessage(tag()
                .append(Component.literal(name(caller) + " is calling you!").withStyle(ChatFormatting.YELLOW))
                .append(button("Answer", ChatFormatting.GREEN, "/phone answer"))
                .append(button("Decline", ChatFormatting.RED, "/phone decline")));
        ding(callee, 1.2F);
        return 1;
    }

    private static int answer(ServerPlayer me, MinecraftServer server) {
        Iterator<Ring> it = rings.iterator();
        while (it.hasNext()) {
            Ring r = it.next();
            if (!r.callee().equals(me.getUUID())) continue;
            it.remove();
            ServerPlayer caller = server.getPlayerList().getPlayer(r.caller());
            if (caller == null) {
                error(me, "They hung up.");
                return 0;
            }
            active.put(caller.getUUID(), me.getUUID());
            active.put(me.getUUID(), caller.getUUID());
            connected(caller, me);
            connected(me, caller);
            return 1;
        }
        error(me, "Nobody is calling you.");
        return 0;
    }

    private static void connected(ServerPlayer p, ServerPlayer other) {
        p.sendSystemMessage(tag()
                .append(Component.literal("Connected with " + name(other) + ".").withStyle(ChatFormatting.GREEN))
                .append(button("Hang Up", ChatFormatting.RED, "/phone hangup")));
    }

    private static int decline(ServerPlayer me, MinecraftServer server) {
        Iterator<Ring> it = rings.iterator();
        while (it.hasNext()) {
            Ring r = it.next();
            if (!r.callee().equals(me.getUUID())) continue;
            it.remove();
            info(me, "Call declined.");
            ServerPlayer caller = server.getPlayerList().getPlayer(r.caller());
            if (caller != null) info(caller, name(me) + " declined your call.");
            return 1;
        }
        error(me, "Nobody is calling you.");
        return 0;
    }

    private static int hangup(ServerPlayer me, MinecraftServer server) {
        UUID partnerId = active.remove(me.getUUID());
        if (partnerId != null) {
            active.remove(partnerId);
            info(me, "Call ended.");
            ServerPlayer partner = server.getPlayerList().getPlayer(partnerId);
            if (partner != null) info(partner, name(me) + " ended the call.");
            return 1;
        }
        Iterator<Ring> it = rings.iterator();
        while (it.hasNext()) {
            Ring r = it.next();
            if (!r.caller().equals(me.getUUID())) continue;
            it.remove();
            info(me, "Call cancelled.");
            ServerPlayer callee = server.getPlayerList().getPlayer(r.callee());
            if (callee != null) info(callee, "Missed call from " + name(me) + ".");
            return 1;
        }
        error(me, "You're not in a call.");
        return 0;
    }

    private static int text(ServerPlayer from, ServerPlayer to, String message) {
        from.sendSystemMessage(Component.literal("[Text to " + name(to) + "] ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(message).withStyle(ChatFormatting.WHITE)));
        to.sendSystemMessage(Component.literal("[Text from " + name(from) + "] ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(message).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" [Reply]").withStyle(s -> s
                        .withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent.SuggestCommand("/phone text " + name(from) + " ")))));
        ding(to, 1.6F);
        return 1;
    }

    // ---------- upkeep ----------

    private static void tick(MinecraftServer server) {
        tickCounter++;
        Iterator<Ring> it = rings.iterator();
        while (it.hasNext()) {
            Ring r = it.next();
            ServerPlayer caller = server.getPlayerList().getPlayer(r.caller());
            ServerPlayer callee = server.getPlayerList().getPlayer(r.callee());
            if (caller == null || callee == null) {
                it.remove();
                continue;
            }
            long age = tickCounter - r.startTick();
            if (age > RING_TICKS) {
                it.remove();
                info(caller, name(callee) + " didn't answer.");
                info(callee, "Missed call from " + name(caller) + ".");
                continue;
            }
            if (age > 0 && age % 30 == 0) ding(callee, 1.2F);
        }
    }

    private static void endAll(UUID id, MinecraftServer server) {
        rings.removeIf(r -> r.caller().equals(id) || r.callee().equals(id));
        UUID partnerId = active.remove(id);
        if (partnerId != null) {
            active.remove(partnerId);
            ServerPlayer partner = server.getPlayerList().getPlayer(partnerId);
            if (partner != null) info(partner, "The call ended (they disconnected).");
        }
    }
}
