package com.example.godwandmeteor;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod(MeteorMod.MOD_ID)
public class MeteorMod {
    public static final String MOD_ID = "godwand_meteor";
    private static final String PROTOCOL = "3";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MOD_ID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    /** Empty packet: "the player pressed the meteor key". The server validates everything. */
    public record CastPacket() {
    }

    /** Server to client: "play the meteor cinematic here". */
    public record FxPacket(int casterId, int delay, double x, double y, double z) {
    }

    public MeteorMod() {
        CHANNEL.registerMessage(1, FxPacket.class,
                (packet, buffer) -> {
                    buffer.writeInt(packet.casterId());
                    buffer.writeInt(packet.delay());
                    buffer.writeDouble(packet.x());
                    buffer.writeDouble(packet.y());
                    buffer.writeDouble(packet.z());
                },
                buffer -> new FxPacket(buffer.readInt(), buffer.readInt(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                (packet, context) -> {
                    context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> ClientFx.start(packet)));
                    context.get().setPacketHandled(true);
                });
        CHANNEL.registerMessage(0, CastPacket.class,
                (packet, buffer) -> { },
                buffer -> new CastPacket(),
                (packet, context) -> {
                    context.get().enqueueWork(() -> MeteorSkill.cast(context.get().getSender()));
                    context.get().setPacketHandled(true);
                });
    }
}
