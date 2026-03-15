package com.example.examplemod;

import com.example.examplemod.Module.Module;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

public class KeyHandler {

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(KeyHandler::onTick);
    }

    private static void onTick(MinecraftClient client) {
        if (client.player == null) return;

        for (Module module : Client.modules) {

            // Тики модулей работают ВСЕГДА — даже в инвентаре, GUI, экране смерти
            if (module.isToggled()) {
                module.onTick(client);
            }
        }

        // Клавиши — только без открытого экрана
        if (client.currentScreen != null) return;

        for (Module module : Client.modules) {
            int key = module.getKey();
            if (key == GLFW.GLFW_KEY_UNKNOWN) continue;

            if (GLFW.glfwGetKey(client.getWindow().getHandle(), key) == GLFW.GLFW_PRESS) {
                if (!module.isKeyDown()) {
                    module.setKeyDown(true);
                    module.toggle();
                }
            } else {
                module.setKeyDown(false);
            }
        }
    }
}