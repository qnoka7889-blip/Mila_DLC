package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

public class WorldTheme extends Module {

    private static WorldTheme instance;

    public WorldTheme() {
        super("WorldTheme", GLFW.GLFW_KEY_UNKNOWN, Category.RENDER);
        instance = this;
    }

    public static boolean isActive() {
        return instance != null && instance.isToggled();
    }

    @Override
    public void onUpdate() {
        if (!isToggled()) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null) return;

        float phase = (System.currentTimeMillis() % ClickGUI.ClickGUIScreen.RAINBOW_PHASE_MS)
                / (float) ClickGUI.ClickGUIScreen.RAINBOW_PHASE_MS;

        int accent = ClickGUI.ClickGUIScreen.activeTheme().accent(phase);

        float r = ((accent >> 16) & 0xFF) / 255f;
        float g = ((accent >> 8)  & 0xFF) / 255f;
        float b =  (accent        & 0xFF) / 255f;

        // Смешиваем с ванильным синим небом (blend = 0.0 ваниль, 1.0 = полный цвет темы)
        float blend = 0.45f;
        float skyR = 0.47f, skyG = 0.66f, skyB = 1.0f;

        float fr = skyR + (r - skyR) * blend;
        float fg = skyG + (g - skyG) * blend;
        float fb = skyB + (b - skyB) * blend;

        RenderSystem.setShaderColor(fr, fg, fb, 1.0f);
    }

    @Override
    public void onDisable() {
        // Возвращаем стандартный туман
        RenderSystem.setShaderColor(0.47f, 0.66f, 1.0f, 1.0f);
    }

    @Override
    public void onEnable() {}
}