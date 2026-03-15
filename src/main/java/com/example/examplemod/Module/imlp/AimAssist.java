package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * AimAssist — плавная наводка для ближнего боя.
 * Порт на архитектуру KillAura (Fabric API, Setting/SettingManager).
 */
public class AimAssist extends Module {

    public enum AimStyle {
        SILENT("Silent"), LEGIT("Legit"), LOCK("Lock");
        final String n; AimStyle(String n) { this.n = n; } @Override public String toString() { return n; }
    }

    public enum TargetPriority {
        DISTANCE("Distance"), HEALTH("Health");
        final String n; TargetPriority(String n) { this.n = n; } @Override public String toString() { return n; }
    }

    // ─── Настройки ──────────────────────────────────────────────────────────────

    private final Setting<Boolean>        playersSetting;
    private final Setting<Boolean>        mobsSetting;
    private final Setting<Boolean>        saveTargetSetting;
    private final Setting<Double>         fovSetting;
    private final Setting<Boolean>        fovCircleSetting;
    private final Setting<AimStyle>       styleSetting;
    private final Setting<Boolean>        rayAimSetting;     // только доводка
    private final Setting<Boolean>        verticalAimSetting;
    private final Setting<Double>         speedSetting;
    private final Setting<TargetPriority> prioritySetting;

    // ─── Состояние ──────────────────────────────────────────────────────────────

    private LivingEntity target     = null;
    private float        aimYaw     = 0f;
    private float        aimPitch   = 0f;
    private float        savedYaw   = 0f;
    private float        savedPitch = 0f;
    private float        rayAlpha   = 1f;

    private final Random random      = new Random();
    private static final float MELEE_RANGE = 4.0f;

    // ─── Конструктор ────────────────────────────────────────────────────────────

    public AimAssist() {
        super("AimAssist", GLFW.GLFW_KEY_UNKNOWN, Category.COMBAT);

        playersSetting     = new Setting<>("Players",     true);
        mobsSetting        = new Setting<>("Mobs",        false);
        saveTargetSetting  = new Setting<>("SaveTarget",  true);
        fovSetting         = new Setting<>("FOV",         90.0, 1.0, 180.0);
        fovCircleSetting   = new Setting<>("FovCircle",   true);
        styleSetting       = new Setting<>("Style",       AimStyle.LEGIT);
        rayAimSetting      = new Setting<>("RayAim",      false);
        verticalAimSetting = new Setting<>("VerticalAim", true);
        speedSetting       = new Setting<>("Speed",       5.0,  1.0, 10.0);
        prioritySetting    = new Setting<>("Priority",    TargetPriority.DISTANCE);

        SettingManager.register(this,
                playersSetting, mobsSetting, saveTargetSetting,
                fovSetting, fovCircleSetting, styleSetting,
                rayAimSetting, verticalAimSetting, speedSetting, prioritySetting);
    }

    // ─── Lifecycle ──────────────────────────────────────────────────────────────

    @Override public void onEnable() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudRenderCallback.EVENT.register(this::onHudRender);
    }

    @Override public void onDisable() { target = null; restoreRotation(); }

    @Override
    public void onUpdate() {

    }

    // ─── Тик ────────────────────────────────────────────────────────────────────

    public void onTick(MinecraftClient mc) {
        if (!isToggled() || mc.player == null || mc.world == null) return;
        ClientPlayerEntity player = mc.player;

        LivingEntity found = findTarget(mc, player);

        // Логика сохранения цели
        if (saveTargetSetting.getValue()) {
            if (target == null || !target.isAlive() || target.distanceTo(player) > MELEE_RANGE * 1.5f)
                target = found;
        } else {
            target = found;
        }

        if (target == null || getFovAngle(player, target) > fovSetting.getValue()) {
            aimYaw = player.getYaw(); aimPitch = player.getPitch();
            return;
        }

        // Legit — каждый тик берём реальный угол камеры как отправную точку
        if (styleSetting.getValue() == AimStyle.LEGIT) {
            aimYaw = player.getYaw(); aimPitch = player.getPitch();
        }

        // Вектор к центру тела цели
        Vec3d vec    = target.getPos().add(0, target.getHeight() / 2.0, 0).subtract(player.getEyePos());
        float tYaw   = aimYaw + wrapAngle((float)(Math.toDegrees(Math.atan2(vec.z, vec.x)) - 90) - aimYaw);
        float tPitch = (float) -Math.toDegrees(Math.atan2(vec.y, Math.hypot(vec.x, vec.z)));

        // RayAim: замедляем наводку когда уже смотрим на цель
        float rayFactor = 1f;
        if (rayAimSetting.getValue()) {
            rayAlpha  = (float) MathHelper.clamp(getFovAngle(player, target) / 15.0, 0.0, 1.0);
            rayFactor = rayAlpha;
        }

        // Скорость: speed=1 → ~0.10, speed=5 → ~0.50, speed=10 → мгновенно
        // Небольшой рандом чтобы движение не выглядело роботом
        float noise = (float) MathHelper.lerp(random.nextDouble(), 0.97, 1.03);
        float spd   = (speedSetting.getValue().floatValue() / 10f) * noise;
        spd = MathHelper.clamp(spd, 0.05f, 1.0f);

        aimYaw = lerp(aimYaw, tYaw, spd * rayFactor);
        if (verticalAimSetting.getValue()) {
            // Вертикаль чуть медленнее горизонтали — выглядит естественно
            float ps = spd * (float) MathHelper.lerp(random.nextDouble(), 0.75, 0.90);
            aimPitch = lerp(aimPitch, tPitch, ps * rayFactor);
        }

        aimYaw   = wrapAngle(aimYaw);
        aimPitch = MathHelper.clamp(aimPitch, -90f, 90f);
        applyRotation(mc, player);
    }

    // ─── HUD: круг FOV ──────────────────────────────────────────────────────────

    private void onHudRender(DrawContext ctx, net.minecraft.client.render.RenderTickCounter rtc) {
        if (!isToggled() || !fovCircleSetting.getValue() || fovSetting.getValue() > 90) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        int cx = mc.getWindow().getScaledWidth() / 2, cy = mc.getWindow().getScaledHeight() / 2;
        int rad = (int)(fovSetting.getValue() * 2), col = rgba(130, 80, 255, 180);
        for (int i = 0; i < 72; i++) {
            if (i % 2 == 0) continue; // пунктир
            double a = Math.toRadians(i * 5.0);
            int x = cx + (int)(Math.cos(a) * rad), y = cy + (int)(Math.sin(a) * rad);
            ctx.fill(x, y, x + 2, y + 2, col);
        }
    }

    // ─── Применение ротации ─────────────────────────────────────────────────────

    private void applyRotation(MinecraftClient mc, ClientPlayerEntity player) {
        switch (styleSetting.getValue()) {
            case SILENT -> {
                // Сохраняем реальный угол, ставим аим-угол для пакетов, восстанавливаем после
                savedYaw = player.getYaw(); savedPitch = player.getPitch();
                player.setYaw(aimYaw); player.setPitch(aimPitch);
                player.headYaw = aimYaw;
                mc.execute(this::restoreRotation);
            }
            case LEGIT -> {
                player.setYaw(aimYaw); player.setPitch(aimPitch);
                player.headYaw = aimYaw;
            }
            case LOCK -> {
                // Жёсткая фиксация взгляда и тела
                player.setYaw(aimYaw); player.setPitch(aimPitch);
                player.headYaw = aimYaw; player.bodyYaw = aimYaw;
            }
        }
    }

    private void restoreRotation() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null && styleSetting.getValue() == AimStyle.SILENT) {
            mc.player.setYaw(savedYaw); mc.player.setPitch(savedPitch);
        }
    }

    // ─── Поиск цели ─────────────────────────────────────────────────────────────

    private LivingEntity findTarget(MinecraftClient mc, ClientPlayerEntity player) {
        List<LivingEntity> list = new ArrayList<>();
        mc.world.getEntities().forEach(e -> {
            if (!(e instanceof LivingEntity le) || le == player || !le.isAlive()) return;
            if (le.distanceTo(player) > MELEE_RANGE || getFovAngle(player, le) > fovSetting.getValue()) return;
            if      (le instanceof PlayerEntity  && playersSetting.getValue()) list.add(le);
            else if (le instanceof HostileEntity && mobsSetting.getValue())    list.add(le);
        });
        if (list.isEmpty()) return null;
        return switch (prioritySetting.getValue()) {
            case HEALTH -> list.stream().min(Comparator.comparingDouble(LivingEntity::getHealth)).orElse(null);
            default     -> list.stream().min(Comparator.comparingDouble(player::distanceTo)).orElse(null);
        };
    }

    // ─── Утилиты ────────────────────────────────────────────────────────────────

    private double getFovAngle(ClientPlayerEntity player, LivingEntity t) {
        Vec3d look = player.getRotationVec(1f);
        Vec3d to   = t.getPos().add(0, t.getHeight() / 2.0, 0).subtract(player.getEyePos()).normalize();
        return Math.toDegrees(Math.acos(MathHelper.clamp(look.dotProduct(to), -1.0, 1.0)));
    }

    static float lerp(float a, float b, float t)  { return a + (b - a) * t; }
    static float wrapAngle(double a)               { a %= 360; if (a >= 180) a -= 360; if (a < -180) a += 360; return (float) a; }
    static int   rgba(int r, int g, int b, int a)  { return (a << 24) | (r << 16) | (g << 8) | b; }

    public LivingEntity getTarget() { return target; }
}