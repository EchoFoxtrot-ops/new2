package dev.villagestates.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.villagestates.Net;
import dev.villagestates.VillageStates;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class ClientSetup {
    public static void register(IEventBus modBus) {
        KeyMapping map = new KeyMapping("key.villagestates.map", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_N, "key.categories.villagestates");
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(map));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(VillageStates.SOLDIER.get(), SoldierRenderer::new));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            while (map.consumeClick()) {
                if (Minecraft.getInstance().player != null) {
                    PacketDistributor.sendToServer(new Net.MapRequest());
                }
            }
        });
    }

    public static void openMap(Net.MapData data) {
        Minecraft.getInstance().setScreen(new MapScreen(data));
    }
}
