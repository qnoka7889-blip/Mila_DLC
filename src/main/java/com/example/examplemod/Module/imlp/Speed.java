package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import org.lwjgl.glfw.GLFW;

public class Speed extends Module {

    private final Setting<Double> speed = new Setting<>("Speed", 2.0, 1.0, 10.0);

    public Speed() {
        super("Speed", GLFW.GLFW_KEY_UNKNOWN, Category.MOVEMENT);
        SettingManager.register(this, speed);
    }

    @Override
    public void onUpdate() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) return;
        if (!isToggled()) return;

        // Амплификатор = Speed - 1 (уровень эффекта)
        int amplifier = (int)(double) speed.getValue() - 1;

        StatusEffectInstance current = mc.player.getStatusEffect(StatusEffects.SPEED);
        if (current == null || current.getDuration() < 20 || current.getAmplifier() != amplifier) {
            mc.player.addStatusEffect(new StatusEffectInstance(
                    StatusEffects.SPEED,
                    Integer.MAX_VALUE,
                    amplifier,
                    false,
                    false,
                    true
            ));
        }
    }

    @Override
    public void onDisable() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) return;
        mc.player.removeStatusEffect(StatusEffects.SPEED);
    }

    @Override public void onEnable() {}
}