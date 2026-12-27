package com.example.godwandmeteor;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Glowing geometry: the portal, rune circles, light beam and shockwave dome. Client only. */
final class Portal {
    private static final double TAU = Math.PI * 2;

    private Portal() {
    }

    static void begin(boolean glow) {
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                glow ? GlStateManager.DestFactor.ONE : GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator.getInstance().getBuilder().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
    }

    static void end() {
        Tesselator.getInstance().end();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void point(Matrix4f m, double x, double y, double z, int rgb, float alpha) {
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.vertex(m, (float) x, (float) y, (float) z)
                .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255,
                        (int) (255 * Math.max(0.0F, Math.min(alpha, 1.0F))))
                .endVertex();
    }

    /** Flat ring between two radii, fading from the inner alpha to the outer alpha. */
    static void ring(PoseStack pose, double inner, double outer, int rgb, float innerAlpha, float outerAlpha) {
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < 96; i++) {
            double a = TAU * i / 96;
            double b = TAU * (i + 1) / 96;
            point(m, Math.cos(a) * inner, 0, Math.sin(a) * inner, rgb, innerAlpha);
            point(m, Math.cos(b) * inner, 0, Math.sin(b) * inner, rgb, innerAlpha);
            point(m, Math.cos(b) * outer, 0, Math.sin(b) * outer, rgb, outerAlpha);
            point(m, Math.cos(a) * outer, 0, Math.sin(a) * outer, rgb, outerAlpha);
        }
    }

    private static void line(Matrix4f m, double x1, double z1, double x2, double z2, double width,
            int rgb, float alpha) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        if (length < 1.0E-4D) {
            return;
        }
        double nx = -(z2 - z1) / length * width / 2;
        double nz = (x2 - x1) / length * width / 2;
        point(m, x1 + nx, 0, z1 + nz, rgb, alpha);
        point(m, x2 + nx, 0, z2 + nz, rgb, alpha);
        point(m, x2 - nx, 0, z2 - nz, rgb, alpha);
        point(m, x1 - nx, 0, z1 - nz, rgb, alpha);
    }

    /** Star polygon: connects every second corner. */
    private static void star(Matrix4f m, int corners, double radius, double spin, double width, int rgb, float alpha) {
        for (int i = 0; i < corners; i++) {
            double a = spin + TAU * i / corners;
            double b = spin + TAU * (i + 2) / corners;
            line(m, Math.cos(a) * radius, Math.sin(a) * radius, Math.cos(b) * radius, Math.sin(b) * radius,
                    width, rgb, alpha);
        }
    }

    /** Short radial marks that read as runes around the circle. */
    private static void runes(Matrix4f m, int count, double radius, double spin, int rgb, float alpha) {
        for (int i = 0; i < count; i++) {
            double a = spin + TAU * i / count;
            double length = radius * (i % 3 == 0 ? 0.11D : 0.06D);
            line(m, Math.cos(a) * radius, Math.sin(a) * radius,
                    Math.cos(a) * (radius + length), Math.sin(a) * (radius + length), radius * 0.025D, rgb, alpha);
            line(m, Math.cos(a) * (radius + length), Math.sin(a) * (radius + length),
                    Math.cos(a + 0.06D) * (radius + length * 0.5D), Math.sin(a + 0.06D) * (radius + length * 0.5D),
                    radius * 0.018D, rgb, alpha);
        }
    }

    private static void spiral(Matrix4f m, double radius, double spin, float alpha) {
        for (int arm = 0; arm < 6; arm++) {
            for (int i = 0; i < 24; i++) {
                double t = i / 24.0D;
                double u = (i + 1) / 24.0D;
                double a = spin + TAU * arm / 6 + t * 4.0D;
                double b = spin + TAU * arm / 6 + u * 4.0D;
                line(m, Math.cos(a) * radius * t, Math.sin(a) * radius * t,
                        Math.cos(b) * radius * u, Math.sin(b) * radius * u,
                        radius * 0.09D * (1 - t) + 0.15D, t < 0.5D ? 0xFFD070 : 0xFF3A10,
                        alpha * (float) (1 - t * 0.7D));
            }
        }
    }

    /** The dark hole in the middle of the sky portal (normal blending). */
    static void voidDisc(PoseStack pose, double radius, float alpha) {
        ring(pose, 0, radius * 0.75D, 0x0A0005, alpha, alpha);
        ring(pose, radius * 0.75D, radius * 1.05D, 0x0A0005, alpha, 0);
    }

    /** The full magic circle (additive blending). */
    static void circle(PoseStack pose, double radius, float time, float alpha) {
        Matrix4f m = pose.last().pose();
        double spin = time * 0.04D;
        spiral(m, radius * 0.72D, -spin * 2.5D, alpha * 0.8F);
        ring(pose, radius * 0.72D, radius * 0.76D, 0xFFE6A0, alpha, alpha);
        ring(pose, radius * 0.76D, radius * 0.90D, 0xFF5A10, alpha * 0.45F, 0);
        ring(pose, radius * 0.97D, radius, 0xFF8020, alpha, alpha);
        ring(pose, radius, radius * 1.18D, 0xFF3000, alpha * 0.35F, 0);
        ring(pose, radius * 1.28D, radius * 1.30D, 0xFFB040, alpha * 0.8F, alpha * 0.8F);
        star(m, 7, radius * 0.97D, spin, radius * 0.018D, 0xFFB040, alpha * 0.9F);
        star(m, 5, radius * 0.55D, -spin * 2.0D, radius * 0.022D, 0xFFE6A0, alpha);
        runes(m, 36, radius * 1.02D, -spin, 0xFFD070, alpha);
        runes(m, 24, radius * 0.80D, spin * 1.7D, 0xFF9030, alpha);
        runes(m, 48, radius * 1.32D, spin * 0.5D, 0xFF6020, alpha * 0.8F);
    }

    /** Column of light from one point to another. */
    static void beam(PoseStack pose, Vec3 from, Vec3 to, double fromRadius, double toRadius, int rgb, float alpha) {
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < 24; i++) {
            double a = TAU * i / 24;
            double b = TAU * (i + 1) / 24;
            point(m, from.x + Math.cos(a) * fromRadius, from.y, from.z + Math.sin(a) * fromRadius, rgb, alpha);
            point(m, from.x + Math.cos(b) * fromRadius, from.y, from.z + Math.sin(b) * fromRadius, rgb, alpha);
            point(m, to.x + Math.cos(b) * toRadius, to.y, to.z + Math.sin(b) * toRadius, rgb, alpha * 0.2F);
            point(m, to.x + Math.cos(a) * toRadius, to.y, to.z + Math.sin(a) * toRadius, rgb, alpha * 0.2F);
        }
    }

    /** Sphere (or dome) used for the meteor glow and the shockwave. */
    static void sphere(PoseStack pose, double radius, boolean dome, int rgb, float alpha) {
        Matrix4f m = pose.last().pose();
        int rows = 12;
        double lowest = dome ? 0 : -Math.PI / 2;
        for (int r = 0; r < rows; r++) {
            double p = lowest + (Math.PI / 2 - lowest) * r / rows;
            double q = lowest + (Math.PI / 2 - lowest) * (r + 1) / rows;
            for (int i = 0; i < 32; i++) {
                double a = TAU * i / 32;
                double b = TAU * (i + 1) / 32;
                point(m, radius * Math.cos(p) * Math.cos(a), radius * Math.sin(p), radius * Math.cos(p) * Math.sin(a), rgb, alpha);
                point(m, radius * Math.cos(p) * Math.cos(b), radius * Math.sin(p), radius * Math.cos(p) * Math.sin(b), rgb, alpha);
                point(m, radius * Math.cos(q) * Math.cos(b), radius * Math.sin(q), radius * Math.cos(q) * Math.sin(b), rgb, alpha * 0.6F);
                point(m, radius * Math.cos(q) * Math.cos(a), radius * Math.sin(q), radius * Math.cos(q) * Math.sin(a), rgb, alpha * 0.6F);
            }
        }
    }
}
