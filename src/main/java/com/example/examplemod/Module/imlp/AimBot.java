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
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Items;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * AimBot — наводка для лука, арбалета и трезубца.
 * Архитектура взята из KillAura (Fabric API, Setting/SettingManager).
 */
public class AimBot extends Module {

    // ─── Энумы ──────────────────────────────────────────────────────────────────

    public enum WeaponMode {
        BOW("Лук"), CROSSBOW("Арбалет"), TRIDENT("Трезубец"), ALL("Все");
        final String n; WeaponMode(String n) { this.n = n; } @Override public String toString() { return n; }
    }

    public enum AimStyle {
        SILENT("Silent"), LEGIT("Legit");
        final String n; AimStyle(String n) { this.n = n; } @Override public String toString() { return n; }
    }

    public enum TargetPriority {
        DISTANCE("Distance"), HEALTH("Health");
        final String n; TargetPriority(String n) { this.n = n; } @Override public String toString() { return n; }
    }

    // ─── Настройки ──────────────────────────────────────────────────────────────

    private final Setting<WeaponMode>     weaponSetting;
    private final Setting<AimStyle>       styleSetting;
    private final Setting<Boolean>        predictionSetting;
    private final Setting<Boolean>        playersSetting;
    private final Setting<Boolean>        mobsSetting;
    private final Setting<Boolean>        fovCircleSetting;
    private final Setting<Double>         fovSetting;
    private final Setting<Double>         distanceSetting;
    private final Setting<Double>         smoothingSetting;
    private final Setting<TargetPriority> prioritySetting;

    // ─── Состояние ──────────────────────────────────────────────────────────────

    private LivingEntity target    = null;
    private float        savedYaw  = 0f;
    private float        savedPitch = 0f;
    private float        aimYaw   = 0f;
    private float        aimPitch = 0f;

    // Гравитация снаряда (компенсация угла на 1 блок дистанции)
    private static final float GRAVITY_BOW      = 0.15f;
    private static final float GRAVITY_CROSSBOW = 0.16f;
    private static final float GRAVITY_TRIDENT  = 0.22f;

    // ─── Конструктор ────────────────────────────────────────────────────────────

    public AimBot() {
        super("AimBot", GLFW.GLFW_KEY_UNKNOWN, Category.COMBAT);

        weaponSetting     = new Setting<>("Weapon",     WeaponMode.ALL);
        styleSetting      = new Setting<>("Style",      AimStyle.LEGIT);
        predictionSetting = new Setting<>("Prediction", true);
        playersSetting    = new Setting<>("Players",    true);
        mobsSetting       = new Setting<>("Mobs",       true);
        fovCircleSetting  = new Setting<>("FovCircle",  true);
        fovSetting        = new Setting<>("FOV",        90.0, 1.0, 180.0);
        distanceSetting   = new Setting<>("Distance",   30.0, 0.0, 100.0);
        smoothingSetting  = new Setting<>("Smoothing",  3.0,  1.0, 10.0);
        prioritySetting   = new Setting<>("Priority",   TargetPriority.DISTANCE);

        SettingManager.register(this,
                weaponSetting, styleSetting, predictionSetting,
                playersSetting, mobsSetting,
                fovCircleSetting, fovSetting, distanceSetting,
                smoothingSetting, prioritySetting);
    }

    // ─── Lifecycle ──────────────────────────────────────────────────────────────

    @Override
    public void onEnable() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudRenderCallback.EVENT.register(this::onHudRender);
    }

    @Override
    public void onDisable() {
        target = null;
        restoreRotation();
    }

    @Override
    public void onUpdate() {

    }

    // ─── Тик ────────────────────────────────────────────────────────────────────

    public void onTick(MinecraftClient mc) {
        if (!isToggled() || mc.player == null || mc.world == null) return;

        ClientPlayerEntity player = mc.player;

        if (!isValidWeaponActive(player)) {
            target = null;
            restoreRotation();
            return;
        }

        target = findTarget(mc, player);

        if (target == null) {
            restoreRotation();
            return;
        }

        float[] rot = computeRotation(player, target);
        aimYaw   = rot[0];
        aimPitch = rot[1];

        applyRotation(mc, player, aimYaw, aimPitch);
    }

    // ─── HUD: круг FOV ──────────────────────────────────────────────────────────

    private void onHudRender(DrawContext ctx, net.minecraft.client.render.RenderTickCounter rtc) {
        if (!isToggled() || !fovCircleSetting.getValue()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !isValidWeaponActive(mc.player)) return;
        if (fovSetting.getValue() > 90) return;

        int cx     = mc.getWindow().getScaledWidth() / 2;
        int cy     = mc.getWindow().getScaledHeight() / 2;
        int radius = (int)(fovSetting.getValue() * 2);
        int color  = rgba(130, 80, 255, 180);
        int steps  = 72;

        for (int i = 0; i < steps; i++) {
            if (i % 2 == 0) continue; // пунктир
            double angle = Math.toRadians((double) i * 360 / steps);
            int x = cx + (int)(Math.cos(angle) * radius);
            int y = cy + (int)(Math.sin(angle) * radius);
            ctx.fill(x, y, x + 2, y + 2, color);
        }
    }

    // ─── Поиск цели ─────────────────────────────────────────────────────────────

    private LivingEntity findTarget(MinecraftClient mc, ClientPlayerEntity player) {
        double range = distanceSetting.getValue();
        double fov   = fovSetting.getValue();
        List<LivingEntity> candidates = new ArrayList<>();

        mc.world.getEntities().forEach(e -> {
            if (!(e instanceof LivingEntity le) || le == player || !le.isAlive()) return;
            if (le.distanceTo(player) > range) return;
            if (getFovAngle(player, le) > fov) return;

            if      (le instanceof PlayerEntity  && playersSetting.getValue()) candidates.add(le);
            else if (le instanceof HostileEntity && mobsSetting.getValue())    candidates.add(le);
        });

        if (candidates.isEmpty()) return null;

        return switch (prioritySetting.getValue()) {
            case HEALTH  -> candidates.stream().min(Comparator.comparingDouble(LivingEntity::getHealth)).orElse(null);
            default      -> candidates.stream().min(Comparator.comparingDouble(player::distanceTo)).orElse(null);
        };
    }

    // ─── Вычисление ротации ─────────────────────────────────────────────────────

    private float[] computeRotation(ClientPlayerEntity player, LivingEntity t) {
        // Предсказание позиции цели
        Vec3d aimPos;
        if (predictionSetting.getValue()) {
            float modif = 10f;
            double px = t.getX() + (t.getX() - t.prevX) * modif;
            double py = t.getY() + (t.getY() - t.prevY) * modif / 5.0 + t.getHeight() / 2.0;
            double pz = t.getZ() + (t.getZ() - t.prevZ) * modif;
            aimPos = new Vec3d(px, py, pz);
        } else {
            aimPos = t.getPos().add(0, t.getHeight() / 2.0, 0);
        }

        // Базовые углы
        Vec3d  eye    = player.getEyePos();
        double dx     = aimPos.x - eye.x;
        double dy     = aimPos.y - eye.y;
        double dz     = aimPos.z - eye.z;
        double dist2d = Math.sqrt(dx * dx + dz * dz);
        float  dist3d = (float) player.distanceTo(t);

        float baseYaw   = (float)(Math.toDegrees(Math.atan2(dz, dx))) - 90f;
        float basePitch = (float)(-Math.toDegrees(Math.atan2(dy, dist2d)));

        // Компенсация гравитации снаряда
        float gravity = getGravityForCurrentWeapon(player);
        float velY    = (float) player.getVelocity().y;
        float correction = dist3d * gravity - velY * dist3d * (velY > 0 ? 0.05f : 0.1f);
        basePitch -= correction;
        basePitch  = MathHelper.clamp(basePitch, -90f, 90f);

        // Сглаживание для Legit
        if (styleSetting.getValue() == AimStyle.LEGIT) {
            float smooth = smoothingSetting.getValue().floatValue();
            float yaw   = lerpAngle(player.getYaw(),   baseYaw,   1f / smooth);
            float pitch = lerpAngle(player.getPitch(),  basePitch, 1f / smooth);
            return new float[]{ yaw, MathHelper.clamp(pitch, -90f, 90f) };
        }

        return new float[]{ baseYaw, basePitch };
    }

    // ─── Применение ротации ─────────────────────────────────────────────────────

    private void applyRotation(MinecraftClient mc, ClientPlayerEntity player, float yaw, float pitch) {
        if (styleSetting.getValue() == AimStyle.SILENT) {
            savedYaw   = player.getYaw();
            savedPitch = player.getPitch();
            player.setYaw(yaw);
            player.setPitch(pitch);
            mc.execute(this::restoreRotation); // восстановить после отправки пакета
        } else {
            // Legit — поворачиваем камеру видимо
            player.setYaw(yaw);
            player.setPitch(pitch);
            player.headYaw = yaw;
        }
    }

    private void restoreRotation() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null && styleSetting.getValue() == AimStyle.SILENT) {
            mc.player.setYaw(savedYaw);
            mc.player.setPitch(savedPitch);
        }
    }

    // ─── Вспомогательные ────────────────────────────────────────────────────────

    /** Проверяет, держит ли игрок активное заряженное/натянутое оружие нужного типа. */
    private boolean isValidWeaponActive(ClientPlayerEntity player) {
        var stack = player.getMainHandStack();
        if (stack == null || stack.isEmpty()) return false;
        var item = stack.getItem();
        WeaponMode mode = weaponSetting.getValue();

        boolean bowOk      = (mode == WeaponMode.BOW      || mode == WeaponMode.ALL) && item == Items.BOW      && player.isUsingItem();
        boolean crossbowOk = (mode == WeaponMode.CROSSBOW || mode == WeaponMode.ALL) && item == Items.CROSSBOW && CrossbowItem.isCharged(stack);
        boolean tridentOk  = (mode == WeaponMode.TRIDENT  || mode == WeaponMode.ALL) && item == Items.TRIDENT  && player.isUsingItem();

        return bowOk || crossbowOk || tridentOk;
    }

    /** Гравитация снаряда для текущего оружия в руке. */
    private float getGravityForCurrentWeapon(ClientPlayerEntity player) {
        var item = player.getMainHandStack().getItem();
        if (item == Items.CROSSBOW) return GRAVITY_CROSSBOW;
        if (item == Items.TRIDENT)  return GRAVITY_TRIDENT;
        return GRAVITY_BOW;
    }

    /**
     * Угол между взглядом игрока и целью (в градусах).
     * Используется для FOV-фильтра.
     */
    private double getFovAngle(ClientPlayerEntity player, LivingEntity target) {
        Vec3d look     = player.getRotationVec(1f);
        Vec3d toTarget = target.getPos().add(0, target.getHeight() / 2.0, 0)
                .subtract(player.getEyePos()).normalize();
        double dot = MathHelper.clamp(look.dotProduct(toTarget), -1.0, 1.0);
        return Math.toDegrees(Math.acos(dot));
    }

    // ─── Математика (идентично KillAura) ────────────────────────────────────────

    static float lerpAngle(float from, float to, float t) { return from + wrapAngle(to - from) * t; }
    static float wrapAngle(double a) { a %= 360; if (a >= 180) a -= 360; if (a < -180) a += 360; return (float) a; }
    static int   rgba(int r, int g, int b, int a) { return (a << 24) | (r << 16) | (g << 8) | b; }

    /** Геттер текущей цели (для рендера / других модулей). */
    public LivingEntity getTarget() { return target; }
}