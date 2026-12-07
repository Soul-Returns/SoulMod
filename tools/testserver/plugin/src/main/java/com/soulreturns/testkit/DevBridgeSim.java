package com.soulreturns.testkit;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import com.mojang.datafixers.util.Pair;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/**
 * What the dev bridge reads that a vanilla/Paper server does not produce: Hypixel's per-tick
 * {@code ClientboundPingPacket} (the server tick clock mods count) and other player entities
 * (fake players: version-2 uuids like Hypixel's NPCs, or version-4 like real accounts), which
 * can walk a circle to exercise position frames and tracking.
 */
final class DevBridgeSim {
    private final SoulTestKit plugin;
    private final Map<UUID, BukkitTask> ticks = new HashMap<>();
    private final Map<String, Npc> npcs = new HashMap<>();
    private int nextId = 1_900_000;
    private int pingId = 0;

    private static final class Npc {
        final int id;
        final UUID uuid;
        final String name;
        final Player viewer;
        final double cx, cy, cz;
        double radius;
        BukkitTask walk;

        Npc(int id, UUID uuid, String name, Player viewer, double cx, double cy, double cz) {
            this.id = id;
            this.uuid = uuid;
            this.name = name;
            this.viewer = viewer;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
        }
    }

    DevBridgeSim(SoulTestKit plugin) {
        this.plugin = plugin;
    }

    private static void send(Player player, Packet<?> packet) {
        var connection = ((CraftPlayer) player).getHandle().connection;
        if (connection != null) connection.send(packet);
    }

    /** One ping per server tick, ids counting down like Hypixel's transactions. */
    boolean ticks(Player player, boolean on) {
        BukkitTask old = ticks.remove(player.getUniqueId());
        if (old != null) old.cancel();
        if (on) ticks.put(player.getUniqueId(), plugin.getServer().getScheduler().runTaskTimer(plugin, () -> send(player, new ClientboundPingPacket(--pingId)), 1L, 1L));
        return on || old != null;
    }

    static UUID uuid(boolean real) {
        var r = ThreadLocalRandom.current();
        long msb = (r.nextLong() & ~0xF000L) | ((real ? 4L : 2L) << 12);
        long lsb = (r.nextLong() & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(msb, lsb);
    }

    String add(Player viewer, String name, boolean real, double dx, double dz) {
        remove(name);
        var loc = viewer.getLocation();
        Npc npc = new Npc(nextId++, uuid(real), name, viewer, loc.getX() + dx, loc.getY(), loc.getZ() + dz);
        var entry = new ClientboundPlayerInfoUpdatePacket.Entry(npc.uuid, new GameProfile(npc.uuid, name), false, 0, GameType.SURVIVAL, null, false, 0, null);
        send(viewer, new ClientboundPlayerInfoUpdatePacket(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER), List.of(entry)));
        send(viewer, new ClientboundAddEntityPacket(npc.id, npc.uuid, npc.cx, npc.cy, npc.cz, 0f, 0f, EntityTypes.PLAYER, 0, Vec3.ZERO, 0.0));
        // All skin parts on (hat, jacket, sleeves, pants, cape), as a real player's client sends by default.
        send(viewer, new ClientboundSetEntityDataPacket(npc.id, List.of(SynchedEntityData.DataValue.create(accessor(Avatar.class, "DATA_PLAYER_MODE_CUSTOMISATION"), (byte) 0x7F))));
        npcs.put(name.toLowerCase(), npc);
        return name + " (" + (real ? "v4 uuid" : "v2 NPC uuid") + ", entity " + npc.id + ") at " + Math.round(npc.cx) + " " + Math.round(npc.cy) + " " + Math.round(npc.cz);
    }

    /** Walks a circle of [radius] around the spawn point, 20 position updates a second. */
    boolean walk(String name, double radius) {
        Npc npc = npcs.get(name.toLowerCase());
        if (npc == null) return false;
        if (npc.walk != null) npc.walk.cancel();
        npc.radius = radius;
        if (radius <= 0) return true;
        long[] t = {0};
        npc.walk = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            double a = (t[0]++) * 0.05;
            double x = npc.cx + Math.cos(a) * npc.radius, z = npc.cz + Math.sin(a) * npc.radius;
            float yaw = (float) Math.toDegrees(a); // facing the direction of travel (-sin a, cos a)
            send(npc.viewer, positionSync(npc.id, new Vec3(x, npc.cy, z), yaw));
            send(npc.viewer, headRotation(npc.id, yaw));
        }, 1L, 1L);
        return true;
    }

    /** Crouching: the shift flag (a discreet nametag) and the crouching pose, as the server sends for a sneaking player. */
    boolean sneak(String name, boolean on) {
        Npc npc = npcs.get(name.toLowerCase());
        if (npc == null) return false;
        send(npc.viewer, new ClientboundSetEntityDataPacket(npc.id, List.of(
            SynchedEntityData.DataValue.create(accessor(Entity.class, "DATA_SHARED_FLAGS_ID"), (byte) (on ? 0x02 : 0)),
            SynchedEntityData.DataValue.create(accessor(Entity.class, "DATA_POSE"), on ? Pose.CROUCHING : Pose.STANDING))));
        return true;
    }

    /** The chest slot: an elytra, an iron chestplate or nothing. */
    boolean equip(String name, String item) {
        Npc npc = npcs.get(name.toLowerCase());
        if (npc == null) return false;
        ItemStack stack = switch (item) {
            case "elytra" -> new ItemStack(Items.ELYTRA);
            case "chest" -> new ItemStack(Items.IRON_CHESTPLATE);
            default -> ItemStack.EMPTY;
        };
        send(npc.viewer, new ClientboundSetEquipmentPacket(npc.id, List.of(Pair.of(EquipmentSlot.CHEST, stack))));
        return true;
    }

    /** Turns body and head to [yaw] (0 = south), standing where it is (a walking npc keeps walking). */
    boolean face(String name, float yaw) {
        Npc npc = npcs.get(name.toLowerCase());
        if (npc == null) return false;
        send(npc.viewer, positionSync(npc.id, new Vec3(npc.cx, npc.cy, npc.cz), yaw));
        send(npc.viewer, headRotation(npc.id, yaw));
        return true;
    }

    private static final java.lang.reflect.Constructor<?> POSITION_SYNC = ClientboundEntityPositionSyncPacket.class.getConstructors()[0];

    /**
     * The position sync for a ground-standing npc. Reflective so one source builds against every server:
     * 26.2 takes (id, PositionMoveRotation, onGround), 26.3 (id, PositionPath, yRot, xRot, onGround), 26.4 adds
     * yHeadRot before onGround.
     */
    private static ClientboundEntityPositionSyncPacket positionSync(int id, Vec3 pos, float yaw) {
        try {
            if (POSITION_SYNC.getParameterCount() == 3) {
                return (ClientboundEntityPositionSyncPacket) POSITION_SYNC.newInstance(id, new PositionMoveRotation(pos, Vec3.ZERO, yaw, 0f), true);
            }
            Object path = Class.forName("net.minecraft.world.entity.PositionPath").getMethod("of", Vec3.class).invoke(null, pos);
            if (POSITION_SYNC.getParameterCount() == 6) {
                return (ClientboundEntityPositionSyncPacket) POSITION_SYNC.newInstance(id, path, yaw, 0f, yaw, true);
            }
            return (ClientboundEntityPositionSyncPacket) POSITION_SYNC.newInstance(id, path, yaw, 0f, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ClientboundEntityPositionSyncPacket changed", e);
        }
    }

    private static ClientboundRotateHeadPacket headRotation(int id, float yaw) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(id);
        buf.writeByte((byte) Math.floor(yaw * 256f / 360f));
        return ClientboundRotateHeadPacket.STREAM_CODEC.decode(buf);
    }

    @SuppressWarnings("unchecked")
    private static <T> EntityDataAccessor<T> accessor(Class<?> owner, String field) {
        try {
            var f = owner.getDeclaredField(field);
            f.setAccessible(true);
            return (EntityDataAccessor<T>) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("no " + owner.getSimpleName() + "." + field, e);
        }
    }

    boolean remove(String name) {
        Npc npc = npcs.remove(name.toLowerCase());
        if (npc == null) return false;
        if (npc.walk != null) npc.walk.cancel();
        send(npc.viewer, new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(npc.id));
        send(npc.viewer, new ClientboundPlayerInfoRemovePacket(List.of(npc.uuid)));
        return true;
    }

    int removeAll() {
        int n = 0;
        for (String name : new ArrayList<>(npcs.keySet())) if (remove(name)) n++;
        return n;
    }

    List<String> list() {
        List<String> out = new ArrayList<>();
        npcs.values().forEach(n -> out.add(n.name + " id " + n.id + " uuid " + n.uuid + (n.radius > 0 ? " walking r=" + n.radius : "")));
        return out;
    }
}
