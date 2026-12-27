package com.example.godwandmeteor;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = MeteorMod.MOD_ID)
public class MeteorSkill {
    private static final ResourceLocation WAND = new ResourceLocation("godwand", "god_wand");
    private static final int COOLDOWN = 20 * 20;
    static final int CHARGE_TICKS = 30;
    static final int FALL_TICKS = 40;
    private static final int SHOWER_COUNT = 16;
    private static final double RANGE = 64.0D;
    private static final double RADIUS = 11.0D;
    private static final float DAMAGE = 80.0F;

    private static final Map<UUID, Long> READY_AT = new HashMap<>();
    private static final List<Meteor> METEORS = new ArrayList<>();

    private static final class Meteor {
        final ServerLevel level;
        final UUID owner;
        final Vec3 target;
        final boolean small;
        int age;

        Meteor(ServerLevel level, UUID owner, Vec3 target, boolean small) {
            this.small = small;
            this.level = level;
            this.owner = owner;
            this.target = target;
        }
    }

    public static void cast(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()
                || !WAND.equals(ForgeRegistries.ITEMS.getKey(player.getMainHandItem().getItem()))) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getServer().getTickCount();
        long left = READY_AT.getOrDefault(player.getUUID(), 0L) - now;
        if (left > 0) {
            player.displayClientMessage(Component.translatable("message.godwand_meteor.cooldown",
                    (left + 19) / 20).withStyle(ChatFormatting.RED), true);
            return;
        }
        HitResult hit = player.pick(RANGE, 1.0F, false);
        if (hit.getType() == HitResult.Type.MISS) {
            player.displayClientMessage(Component.translatable("message.godwand_meteor.no_target"), true);
            return;
        }
        READY_AT.put(player.getUUID(), now + COOLDOWN);
        Vec3 at = hit.getLocation();
        launch(level, player, at, 0);
        // the shower: small meteors that land around the main one, one after another
        for (int i = 0; i < SHOWER_COUNT; i++) {
            double angle = Math.PI * 2 * i / SHOWER_COUNT + level.random.nextDouble() * 0.5D;
            double distance = 6.0D + level.random.nextDouble() * 6.0D;
            double x = at.x + Math.cos(angle) * distance;
            double z = at.z + Math.sin(angle) * distance;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
            // under a roof the surface is far above, so keep the height of the main target
            double height = Math.abs(y - at.y) > 8 ? at.y : y;
            launch(level, player, new Vec3(x, height, z), 6 + i * 3);
        }
        player.displayClientMessage(Component.translatable("message.godwand_meteor.cast")
                .withStyle(ChatFormatting.GOLD), true);
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.0F, 0.6F);
    }

    private static void launch(ServerLevel level, ServerPlayer player, Vec3 target, int delay) {
        Meteor meteor = new Meteor(level, player.getUUID(), target, delay > 0);
        meteor.age = -delay;
        METEORS.add(meteor);
        MeteorMod.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension),
                new MeteorMod.FxPacket(player.getId(), delay, target.x, target.y, target.z));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Iterator<Meteor> iterator = METEORS.iterator();
        while (iterator.hasNext()) {
            Meteor m = iterator.next();
            if (m.level != event.level) {
                continue;
            }
            if (++m.age >= CHARGE_TICKS + FALL_TICKS) {
                impact(m);
                iterator.remove();
            }
        }
    }

    private static void impact(Meteor m) {
        ServerPlayer owner = m.level.getServer().getPlayerList().getPlayer(m.owner);
        Vec3 c = m.target;
        double radius = m.small ? 4.0D : RADIUS;
        float damage = m.small ? 20.0F : DAMAGE;

        AABB area = new AABB(c, c).inflate(radius);
        for (LivingEntity enemy : m.level.getEntitiesOfClass(LivingEntity.class, area,
                e -> e instanceof Enemy && e.position().distanceTo(c) <= radius)) {
            enemy.hurt(m.level.damageSources().explosion(null, owner), damage);
            enemy.knockback(2.5D, c.x - enemy.getX(), c.z - enemy.getZ());
            enemy.hurtMarked = true;
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        METEORS.clear();
        READY_AT.clear();
    }
}
