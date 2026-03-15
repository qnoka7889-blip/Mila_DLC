package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import org.lwjgl.glfw.GLFW;

public class Fullbright extends Module {

    private static final int DURATION = Integer.MAX_VALUE; // бесконечно
    private static final int AMPLIFIER = 0;

    public Fullbright() {
        super("Fullbright", GLFW.GLFW_KEY_F, Category.RENDER);
    }

    @Override
    public void onEnable() {
        applyEffect();
    }

    @Override
    public void onDisable() {
        removeEffect();
    }

    @Override
    public void onUpdate() {
        if (!isToggled()) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) return;

        StatusEffectInstance current = mc.player.getStatusEffect(StatusEffects.NIGHT_VISION);
        if (current == null || current.getDuration() < 100) {
            applyEffect();
        }
    }

    private void applyEffect() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) return;

        mc.player.addStatusEffect(
                new StatusEffectInstance(
                        StatusEffects.NIGHT_VISION,
                        DURATION,
                        AMPLIFIER,
                        false,
                        false,
                        true
                )
        );
    }

    private void removeEffect() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) return;

        mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
    }
}