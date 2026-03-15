package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * Criticals — пакетные криты на земле.
 * Архитектура — KillAura (Fabric API, Setting/SettingManager).
 *
 * Отправляет фейковые позиционные пакеты перед атакой, чтобы сервер
 * засчитал удар как критический (игрок "в воздухе").
 *
 * Вызови doPacketCrit() из KillAura прямо перед attackEntity().
 */
public class Criticals extends Module {

    // ─── Режимы ─────────────────────────────────────────────────────────────────

    public enum CritMode {
        VANILLA("Vanilla"),
        NCP("NCP"),
        RWCOLLISION("RWCollision"),
        GRIM("Grim");

        final String n;
        CritMode(String n) { this.n = n; }
        @Override public String toString() { return n; }
    }

    // ─── Настройки ──────────────────────────────────────────────────────────────

    private final Setting<CritMode> modeSetting;
    private final Setting<Boolean>  onlyOnGroundSetting;

    // ─── Конструктор ────────────────────────────────────────────────────────────

    public Criticals() {
        super("Criticals", GLFW.GLFW_KEY_UNKNOWN, Category.COMBAT);

        modeSetting        = new Setting<>("Mode",        CritMode.VANILLA);
        onlyOnGroundSetting = new Setting<>("OnlyGround", true);

        SettingManager.register(this, modeSetting, onlyOnGroundSetting);
    }

    // ─── Lifecycle ──────────────────────────────────────────────────────────────

    @Override
    public void onUpdate() {

    }

    @Override public void onEnable()  {}
    @Override public void onDisable() {}

    // ─── Публичный API — вызывается из KillAura перед attackEntity() ─────────────

    /**
     * Отправляет нужные пакеты чтобы сервер засчитал следующий удар как крит.
     * Вернёт true если пакеты были отправлены.
     */
    public boolean doPacketCrit(MinecraftClient mc) {
        if (!isToggled() || mc.player == null) return false;
        ClientPlayerEntity player = mc.player;

        // Для RWCollision нам нужно быть на земле, для остальных — не обязательно
        if (onlyOnGroundSetting.getValue()) {
            if (modeSetting.getValue() == CritMode.RWCOLLISION && !player.isOnGround()) return false;
        }

        // Нельзя крититься в воде, лаве, на лестнице и т.п.
        if (player.isTouchingWater() || player.isInLava() || player.isClimbing()) return false;
        if (player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS)) return false;

        Vec3d pos  = player.getPos();
        double x   = pos.x, y = pos.y, z = pos.z;
        float  yaw = player.getYaw(), pitch = player.getPitch();

        switch (modeSetting.getValue()) {

            case VANILLA -> {
                // Классика: если на земле — прыжок-пакет вверх+вниз, если в воздухе — пакет вниз
                if (player.isOnGround()) {
                    sendPos(mc, x, y + 1e-6, z, yaw, pitch, true);
                    sendPos(mc, x, y,          z, yaw, pitch, false);
                } else {
                    sendPos(mc, x, y - 1e-6, z, yaw, pitch, false);
                }
            }

            case NCP -> {
                // NCP bypass: tiny upward offset
                sendPos(mc, x, y + 0.000000271875, z, yaw, pitch, false);
                sendPos(mc, x, y,                  z, yaw, pitch, false);
            }

            case RWCOLLISION -> {
                // RWCollision: onGround=true + tiny Y, затем назад
                if (player.hurtTime == 0) {
                    sendPos(mc, x, y + 1e-6, z, yaw, pitch, true);
                    sendPos(mc, x, y,          z, yaw, pitch, false);
                }
            }

            case GRIM -> {
                // Grim bypass: отправляем три пакета — вниз, вверх, обратно
                if (!player.isOnGround()) {
                    sendPos(mc, x, y - 1e-6, z, yaw, pitch, false);
                    sendPos(mc, x, y + 1e-6, z, yaw, pitch, false);
                    sendPos(mc, x, y,          z, yaw, pitch, false);
                }
            }
        }

        return true;
    }

    /** Удобная проверка: можно ли вообще крититься прямо сейчас. */
    public boolean canCrit(MinecraftClient mc) {
        if (!isToggled() || mc.player == null) return false;
        ClientPlayerEntity p = mc.player;
        if (p.isTouchingWater() || p.isInLava() || p.isClimbing()) return false;
        if (modeSetting.getValue() == CritMode.GRIM && p.isOnGround()) return false;
        return true;
    }

    // ─── Утилиты ────────────────────────────────────────────────────────────────

    private void sendPos(MinecraftClient mc, double x, double y, double z,
                         float yaw, float pitch, boolean onGround) {
        mc.player.networkHandler.sendPacket(
                new PlayerMoveC2SPacket.Full(x, y, z, yaw, pitch, onGround, false)
        );
    }
}
