package com.example.godwandmeteor;

import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public class ClientKeys {
    private static final KeyMapping CAST = new KeyMapping("key.godwand_meteor.cast",
            GLFW.GLFW_KEY_G, "key.categories.godwand_meteor");

    @Mod.EventBusSubscriber(modid = MeteorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Registration {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(CAST);
        }
    }

    @Mod.EventBusSubscriber(modid = MeteorMod.MOD_ID, value = Dist.CLIENT)
    public static class Input {
        @SubscribeEvent
        public static void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            while (CAST.consumeClick()) {
                MeteorMod.CHANNEL.sendToServer(new MeteorMod.CastPacket());
            }
        }
    }
}
