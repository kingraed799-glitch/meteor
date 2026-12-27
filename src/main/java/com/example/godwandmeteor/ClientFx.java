package com.example.godwandmeteor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** The whole cinematic: summoning circle, falling meteor, impact. Client only. */
@Mod.EventBusSubscriber(modid = MeteorMod.MOD_ID, value = Dist.CLIENT)
public class ClientFx {
    private static final int CHARGE = MeteorSkill.CHARGE_TICKS;
    private static final int IMPACT = CHARGE + MeteorSkill.FALL_TICKS;
    private static final int END = IMPACT + 40;
    private static final DustParticleOptions ORANGE = new DustParticleOptions(new Vector3f(1.0F, 0.4F, 0.0F), 3.0F);
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(0.8F, 0.05F, 0.0F), 2.5F);
    private static final List<Scene> SCENES = new ArrayList<>();

    private static final class Scene {
        final ClientLevel level;
        final int casterId;
        final Vec3 target;
        final Vec3 sky;
        final boolean small;
        int age;

        Scene(ClientLevel level, int casterId, int delay, Vec3 target) {
            this.small = delay > 0;
            this.age = -delay;
            this.level = level;
            this.casterId = casterId;
            this.target = target;
            this.sky = target.add(14.0D, 38.0D, 14.0D);
        }

        Vec3 meteorAt(float age) {
            double t = Mth.clamp((age - CHARGE) / (IMPACT - CHARGE), 0.0F, 1.0F);
            return sky.lerp(target, t * t * t * 0.6D + t * 0.4D);
        }
    }

    public static void start(MeteorMod.FxPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            SCENES.add(new Scene(level, packet.casterId(), packet.delay(), new Vec3(packet.x(), packet.y(), packet.z())));
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.isPaused()) {
            return;
        }
        SCENES.removeIf(s -> s.level != mc.level || s.age >= END);
        for (Scene s : SCENES) {
            s.age++;
            if (!s.small && s.age < IMPACT) {
                summon(s);
            }
            if (s.age >= CHARGE && s.age < IMPACT) {
                fall(s);
            }
            if (s.age >= IMPACT) {
                aftermath(s);
            }
        }
    }

    private static void summon(Scene s) {
        double spin = s.age * 0.08D;
        ring(s, ParticleTypes.SMALL_FLAME, s.target.add(0, 0.2D, 0), 7.0D, 32, spin);

        Entity caster = s.level.getEntity(s.casterId);
        if (caster != null && s.age <= CHARGE) {
            Vec3 feet = caster.position();
            ring(s, ORANGE, feet.add(0, 0.1D, 0), 2.0D, 24, spin * 3.0D);
            for (int i = 0; i < 4; i++) {
                double angle = s.age * 0.35D + i * Math.PI / 2;
                add(s, ParticleTypes.FLAME, onCircle(feet.add(0, s.age / 15.0D, 0), 1.2D, angle), Vec3.ZERO);
            }
        }
        if (s.age % 10 == 1 && s.age <= CHARGE) {
            sound(s, s.target, SoundEvents.RESPAWN_ANCHOR_CHARGE, 4.0F, 0.6F + s.age / 40.0F);
        }
    }

    private static void fall(Scene s) {
        RandomSource random = s.level.random;
        Vec3 now = s.meteorAt(s.age);
        Vec3 last = s.meteorAt(s.age - 1);
        for (int i = 0; i < (s.small ? 20 : 70); i++) {
            Vec3 at = last.lerp(now, random.nextDouble()).add(jitter(random, s.small ? 0.7D : 1.8D));
            ParticleOptions type = i % 7 == 0 ? ParticleTypes.LARGE_SMOKE
                    : i % 3 == 0 ? ORANGE : ParticleTypes.FLAME;
            add(s, type, at, jitter(random, 0.08D));
        }
        if (s.age == CHARGE && !s.small) {
            sound(s, s.target, SoundEvents.ENDER_DRAGON_GROWL, 6.0F, 0.5F);
        }
    }

    private static void aftermath(Scene s) {
        RandomSource random = s.level.random;
        int t = s.age - IMPACT;
        Vec3 ground = s.target.add(0, 0.3D, 0);
        if (s.small) {
            if (t == 0) {
                add(s, ParticleTypes.EXPLOSION_EMITTER, ground, Vec3.ZERO);
                for (int i = 0; i < 40; i++) {
                    add(s, ParticleTypes.FLAME, ground, new Vec3(random.nextGaussian() * 0.2D,
                            random.nextDouble() * 0.4D, random.nextGaussian() * 0.2D));
                }
                sound(s, ground, SoundEvents.GENERIC_EXPLODE, 3.0F, 0.9F);
            }
            if (t < 8) {
                ring(s, ORANGE, ground, t * 0.6D, 32, 0);
            }
            return;
        }
        if (t == 0) {
            add(s, ParticleTypes.FLASH, ground.add(0, 2, 0), Vec3.ZERO);
            for (int i = 0; i < 6; i++) {
                add(s, ParticleTypes.EXPLOSION_EMITTER, ground.add(jitter(random, 3.0D)), Vec3.ZERO);
            }
            for (int i = 0; i < 500; i++) {
                Vec3 speed = new Vec3(random.nextGaussian() * 0.35D, random.nextDouble() * 0.9D,
                        random.nextGaussian() * 0.35D);
                add(s, i % 4 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, ground, speed);
            }
            sound(s, ground, SoundEvents.GENERIC_EXPLODE, 8.0F, 0.5F);
            sound(s, ground, SoundEvents.LIGHTNING_BOLT_THUNDER, 8.0F, 0.6F);
        }
        if (t < 14) {
            // two expanding shockwaves and a rising pillar of fire
            ring(s, ParticleTypes.CLOUD, ground, t * 2.0D, 120, 0);
            ring(s, ORANGE, ground.add(0, 0.5D, 0), t * 1.4D, 96, t * 0.2D);
            for (int i = 0; i < 40; i++) {
                add(s, ParticleTypes.FLAME, ground.add(jitter(random, 1.2D)).add(0, random.nextDouble() * t * 1.5D, 0),
                        new Vec3(0, 0.15D, 0));
            }
        } else if (t % 2 == 0) {
            for (int i = 0; i < 8; i++) {
                add(s, ParticleTypes.CAMPFIRE_COSY_SMOKE, ground.add(jitter(random, 4.0D)), new Vec3(0, 0.06D, 0));
            }
        }
    }

    /** A spinning cluster of magma and obsidian blocks. */
    @SubscribeEvent
    public static void onRenderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SCENES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        for (Scene s : SCENES) {
            float age = s.age + event.getPartialTick();
            if (s.level != mc.level || age < CHARGE || s.age >= IMPACT) {
                continue;
            }
            Vec3 at = s.meteorAt(age).subtract(camera);
            float grow = Math.min((age - CHARGE) / 8.0F, 1.0F);
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.YP.rotationDegrees(age * 9.0F));
            pose.mulPose(Axis.XP.rotationDegrees(age * 13.0F));
            float size = s.small ? grow * 0.4F : grow * 1.8F;
            pose.scale(size, size, size);
            for (int x = -2; x <= 2; x++) {
                for (int y = -2; y <= 2; y++) {
                    for (int z = -2; z <= 2; z++) {
                        if (x * x + y * y + z * z > 5) {
                            continue;
                        }
                        pose.pushPose();
                        pose.translate(x - 0.5D, y - 0.5D, z - 0.5D);
                        boolean hot = Math.floorMod(x * 3 + y * 5 + z * 7, 3) != 0;
                        mc.getBlockRenderer().renderSingleBlock(
                                (hot ? Blocks.MAGMA_BLOCK : Blocks.OBSIDIAN).defaultBlockState(),
                                pose, buffers, 0xF000F0, OverlayTexture.NO_OVERLAY);
                        pose.popPose();
                    }
                }
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        Entity viewer = Minecraft.getInstance().player;
        if (viewer == null) {
            return;
        }
        for (Scene s : SCENES) {
            float age = s.age + (float) event.getPartialTick();
            float near = 1.0F - (float) Math.min(viewer.position().distanceTo(s.target) / 90.0D, 1.0D);
            float power = 0;
            if (age >= IMPACT) {
                power = 11.0F * Math.max(0, 1.0F - (age - IMPACT) / 35.0F);
            } else if (age >= CHARGE) {
                power = 1.2F * (age - CHARGE) / (IMPACT - CHARGE);
            }
            power *= s.small ? near * 0.3F : near;
            event.setPitch(event.getPitch() + Mth.sin(age * 2.7F) * power);
            event.setYaw(event.getYaw() + Mth.sin(age * 3.9F) * power * 0.6F);
            event.setRoll(event.getRoll() + Mth.sin(age * 2.1F) * power * 0.5F);
        }
    }

    /** The screen turns red while the sky opens and the meteor falls. */
    @SubscribeEvent
    public static void onDarken(RenderGuiEvent.Pre event) {
        Entity viewer = Minecraft.getInstance().player;
        for (Scene s : SCENES) {
            if (s.small || viewer == null || s.age >= IMPACT || viewer.position().distanceTo(s.target) > 90) {
                continue;
            }
            int alpha = (int) (80 * Math.min(s.age / (float) CHARGE, 1.0F));
            event.getGuiGraphics().fill(0, 0, event.getWindow().getGuiScaledWidth(),
                    event.getWindow().getGuiScaledHeight(), (alpha << 24) | 0x500000);
            break;
        }
    }

    /** Cinematic bars, then a white frame, a dark frame and a fading orange flash on impact. */
    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        Entity viewer = Minecraft.getInstance().player;
        for (Scene s : SCENES) {
            if (s.small || viewer == null || viewer.position().distanceTo(s.target) > 90) {
                continue;
            }
            int width = event.getWindow().getGuiScaledWidth();
            int height = event.getWindow().getGuiScaledHeight();
            float age = s.age + event.getPartialTick();
            float bars = Mth.clamp(Math.min(age / 10.0F, (IMPACT + 30 - age) / 10.0F), 0.0F, 1.0F);
            int bar = (int) (height * 0.11F * bars);
            event.getGuiGraphics().fill(0, 0, width, bar, 0xFF000000);
            event.getGuiGraphics().fill(0, height - bar, width, height, 0xFF000000);

            float t = age - IMPACT;
            if (t >= 0 && t < 2) {
                event.getGuiGraphics().fill(0, 0, width, height, 0xE6FFFFFF);
            } else if (t >= 2 && t < 4) {
                event.getGuiGraphics().fill(0, 0, width, height, 0xC0100000);
            } else if (t >= 4 && t < 18) {
                int alpha = (int) (170 * (1.0F - (t - 4) / 14.0F));
                event.getGuiGraphics().fill(0, 0, width, height, (alpha << 24) | 0xFF9A40);
            }
            break;
        }
    }

    /** The view widens while the meteor falls and punches out on impact. */
    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        for (Scene s : SCENES) {
            if (s.small || s.age < CHARGE) {
                continue;
            }
            float age = s.age + (float) event.getPartialTick();
            double extra = age < IMPACT
                    ? 8.0D * (age - CHARGE) / (IMPACT - CHARGE)
                    : 22.0D * Math.max(0, 1.0F - (age - IMPACT) / 20.0F);
            event.setFOV(event.getFOV() + extra);
            break;
        }
    }

    /** Portal in the sky, rune circle on the ground, light beam and shockwave dome. */
    @SubscribeEvent
    public static void onRenderGlow(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        for (Scene s : SCENES) {
            if (s.small || s.level != Minecraft.getInstance().level) {
                continue;
            }
            float age = s.age + event.getPartialTick();
            Vec3 sky = s.sky.subtract(camera);
            Vec3 ground = s.target.subtract(camera).add(0, 0.15D, 0);
            float open = Math.min(age / (CHARGE * 0.7F), 1.0F);
            float back = open - 1.0F;
            float scale = 1.0F + 2.70158F * back * back * back + 1.70158F * back * back; // overshoot
            float fade = Mth.clamp((IMPACT + 30 - age) / 20.0F, 0.0F, 1.0F);
            double radius = 17.0D * scale * (0.3D + 0.7D * fade);

            pose.pushPose();
            pose.translate(sky.x, sky.y, sky.z);
            Portal.begin(false);
            Portal.voidDisc(pose, radius * 0.72D, 0.9F * fade);
            Portal.end();
            Portal.begin(true);
            Portal.circle(pose, radius, age, fade);
            pose.translate(0, 2.5D, 0);
            Portal.circle(pose, radius * 0.6D, -age * 1.6F, fade * 0.6F);
            pose.translate(0, 2.5D, 0);
            Portal.circle(pose, radius * 0.35D, age * 2.2F, fade * 0.5F);
            Portal.end();
            pose.popPose();

            Portal.begin(true);
            pose.pushPose();
            pose.translate(ground.x, ground.y, ground.z);
            Portal.circle(pose, 8.0D * scale, -age * 0.8F, 0.8F * fade);
            pose.popPose();

            if (age < IMPACT) {
                // thin guiding beam that thickens as the meteor arrives
                float near = Mth.clamp((age - CHARGE) / (IMPACT - CHARGE), 0.0F, 1.0F);
                Portal.beam(pose, sky, ground, 1.0D + near * 4.0D, 0.3D + near * 2.0D, 0xFF6010,
                        0.12F + near * 0.2F);
                if (age >= CHARGE) {
                    Vec3 meteor = s.meteorAt(age).subtract(camera);
                    pose.pushPose();
                    pose.translate(meteor.x, meteor.y, meteor.z);
                    Portal.sphere(pose, 5.0D, false, 0xFF7010, 0.22F);
                    Portal.sphere(pose, 6.5D + Math.sin(age) * 0.4D, false, 0xFF2000, 0.10F);
                    pose.popPose();
                }
            } else {
                float t = age - IMPACT;
                float out = Math.max(0, 1.0F - t / 24.0F);
                Portal.beam(pose, ground, ground.add(0, 60.0D, 0), 6.0D * out + 0.1D, 2.0D * out, 0xFFD080, 0.6F * out);
                pose.pushPose();
                pose.translate(ground.x, ground.y, ground.z);
                Portal.sphere(pose, 2.0D + t * 1.4D, true, 0xFFB050, 0.35F * out);
                Portal.ring(pose, t * 1.9D, t * 1.9D + 3.0D, 0xFFE0A0, 0.8F * out, 0);
                pose.popPose();
            }
            Portal.end();
        }
    }

    /** First person: raise the wand while summoning, then slam it down. */
    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        Entity player = Minecraft.getInstance().player;
        if (player == null || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        for (Scene s : SCENES) {
            float age = s.age + event.getPartialTick();
            if (s.casterId != player.getId() || age > CHARGE + 8) {
                continue;
            }
            float lift = age <= CHARGE
                    ? Mth.sin(Math.min(age / 12.0F, 1.0F) * Mth.HALF_PI)
                    : 1.0F - (age - CHARGE) / 4.0F;
            lift = Math.max(lift, -0.5F * Mth.sin((age - CHARGE) / 8.0F * Mth.PI));
            event.getPoseStack().translate(0.0D, lift * 0.35D, 0.0D);
            break;
        }
    }

    private static Vec3 onCircle(Vec3 center, double radius, double angle) {
        return center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    private static void ring(Scene s, ParticleOptions type, Vec3 center, double radius, int points, double spin) {
        for (int i = 0; i < points; i++) {
            if ((i + s.age) % 2 == 0) {
                add(s, type, onCircle(center, radius, spin + Math.PI * 2 * i / points), Vec3.ZERO);
            }
        }
    }

    private static Vec3 jitter(RandomSource random, double size) {
        return new Vec3((random.nextDouble() - 0.5D) * 2 * size, (random.nextDouble() - 0.5D) * 2 * size,
                (random.nextDouble() - 0.5D) * 2 * size);
    }

    private static void add(Scene s, ParticleOptions type, Vec3 p, Vec3 v) {
        s.level.addParticle(type, true, p.x, p.y, p.z, v.x, v.y, v.z);
    }

    private static void sound(Scene s, Vec3 p, SoundEvent sound, float volume, float pitch) {
        s.level.playLocalSound(p.x, p.y, p.z, sound, SoundSource.PLAYERS, volume, pitch, false);
    }
}
