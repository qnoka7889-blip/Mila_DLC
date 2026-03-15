package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.effect.StatusEffects;
import org.lwjgl.glfw.GLFW;

public class NoRender extends Module {

    // Что можно сделать БЕЗ миксинов (через onTick):
    private final Setting<Boolean> noBadEffects; // убирает тошноту
    private final Setting<Boolean> noItems;       // удаляет предметы с земли
    private final Setting<Boolean> noHolograms;   // удаляет armor stands (голограммы)
    private final Setting<Boolean> noItemFrames;  // удаляет рамки

    // Что НЕЛЬЗЯ без миксинов (оставлены как заглушки для будущего):
    // noFire       — требует MixinGameRenderer
    // noCameraClip — требует MixinCamera
    // noParticles  — требует MixinParticleManager

    public NoRender() {
        super("NoRender", GLFW.GLFW_KEY_UNKNOWN, Category.RENDER);
        noBadEffects = new Setting<>("NoBadEffects", true);
        noItems      = new Setting<>("NoItems",      false);
        noHolograms  = new Setting<>("NoHolograms",  false);
        noItemFrames = new Setting<>("NoItemFrames", false);
        SettingManager.register(this, noBadEffects, noItems, noHolograms, noItemFrames);
    }

    @Override public void onEnable()  {}
    @Override public void onDisable() {}

    @Override
    public void onUpdate() {

    }

    @Override
    public void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;

        // Убираем эффект тошноты (визуальный эффект качания)
        if (noBadEffects.getValue()) {
            mc.player.removeStatusEffect(StatusEffects.NAUSEA);
        }

        // Удаляем ненужные сущности
        if (noItems.getValue() || noHolograms.getValue() || noItemFrames.getValue()) {
            try {
                for (Entity e : mc.world.getEntities()) {
                    if (noItems.getValue() && e instanceof ItemEntity) {
                        mc.world.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
                    }
                    if (noHolograms.getValue() && e instanceof ArmorStandEntity as && as.isInvisible() && as.hasNoGravity()) {
                        mc.world.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
                    }
                    if (noItemFrames.getValue() && e instanceof ItemFrameEntity) {
                        mc.world.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
                    }
                }
            } catch (Exception ignored) {}
        }
    }
}