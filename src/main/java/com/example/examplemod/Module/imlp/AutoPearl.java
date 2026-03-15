package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWScrollCallbackI;

/**
 * AutoPearl — бросок перла на прокрутку колёсика мыши.
 * Архитектура — KillAura (Fabric API, Setting/SettingManager).
 *
 * Прокрути колёсико вниз (или вверх — зависит от настройки ScrollDir)
 * чтобы мгновенно кинуть перл в направлении взгляда.
 *
 * Дополнительно: авто-перл за чужим перлом (если включён AutoFollow).
 */
public class AutoPearl extends Module {

    // ─── Настройки ──────────────────────────────────────────────────────────────

    public enum ScrollDir {
        DOWN("Вниз"), UP("Вверх"), BOTH("Оба");
        final String n; ScrollDir(String n) { this.n = n; } @Override public String toString() { return n; }
    }

    private final Setting<ScrollDir> scrollDirSetting;
    private final Setting<Boolean>   autoFollowSetting;   // авто-перл за вражеским перлом
    private final Setting<Double>    minHealthSetting;     // анти-selfkill
    private final Setting<Double>    delayMsSetting;       // антиспам (мс)

    // ─── Состояние ──────────────────────────────────────────────────────────────

    private long         lastThrowTime   = 0;
    private boolean      pendingThrow    = false;   // колёсико нажато — кидаем на следующем тике
    private int          ourLastPearlId  = -1;
    private int          lastEnemyPearlId = -1;
    private BlockPos     followTarget    = null;

    // Ротация для броска (авто-follow)
    private float        throwYaw, throwPitch;
    private int          syncTick        = 0;
    private Runnable     postAction      = null;

    // GLFW scroll callback
    private GLFWScrollCallbackI prevScrollCallback = null;
    private long                windowHandle       = 0L;

    // ─── Конструктор ────────────────────────────────────────────────────────────

    public AutoPearl() {
        super("AutoPearl", GLFW.GLFW_KEY_UNKNOWN, Category.PLAYER);

        scrollDirSetting  = new Setting<>("ScrollDir",  ScrollDir.DOWN);
        autoFollowSetting = new Setting<>("AutoFollow", true);
        minHealthSetting  = new Setting<>("MinHealth",  5.0, 1.0, 20.0);
        delayMsSetting    = new Setting<>("Delay",      1000.0, 100.0, 5000.0);

        SettingManager.register(this, scrollDirSetting, autoFollowSetting,
                minHealthSetting, delayMsSetting);
    }

    // ─── Lifecycle ──────────────────────────────────────────────────────────────

    @Override
    public void onEnable() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getWindow() != null) {
            windowHandle = mc.getWindow().getHandle();
            registerScrollCallback();
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    @Override
    public void onDisable() {
        restoreScrollCallback();
        pendingThrow  = false;
        postAction    = null;
        followTarget  = null;
        syncTick      = 0;
    }

    @Override
    public void onUpdate() {

    }

    // ─── GLFW Scroll Callback ────────────────────────────────────────────────────

    private void registerScrollCallback() {
        prevScrollCallback = GLFW.glfwSetScrollCallback(windowHandle, (window, dx, dy) -> {
            // Цепочка: сначала отдаём событие оригинальному обработчику
            if (prevScrollCallback != null) prevScrollCallback.invoke(window, dx, dy);

            if (!isToggled()) return;
            MinecraftClient mc = MinecraftClient.getInstance();
            // Не срабатываем если открыто меню
            if (mc.currentScreen != null) return;

            boolean scrollDown = dy < 0;
            boolean scrollUp   = dy > 0;

            boolean triggered = switch (scrollDirSetting.getValue()) {
                case DOWN -> scrollDown;
                case UP   -> scrollUp;
                case BOTH -> scrollDown || scrollUp;
            };

            if (triggered) pendingThrow = true;
        });
    }

    private void restoreScrollCallback() {
        if (windowHandle != 0L && prevScrollCallback != null) {
            GLFW.glfwSetScrollCallback(windowHandle, prevScrollCallback);
            prevScrollCallback = null;
        }
    }

    // ─── Тик ────────────────────────────────────────────────────────────────────

    public void onTick(MinecraftClient mc) {
        if (!isToggled() || mc.player == null || mc.world == null) return;
        ClientPlayerEntity player = mc.player;

        // Следим за нашим выпущенным перлом
        for (var e : mc.world.getEntities()) {
            if (e instanceof EnderPearlEntity pearl) {
                if (pearl.getOwner() == player) {
                    ourLastPearlId = pearl.getId();
                }
            }
        }

        // Отложенный бросок (postAction после syncTick тиков)
        if (postAction != null) {
            if (syncTick > 2) {
                postAction.run();
                postAction = null;
                syncTick   = 0;
            } else {
                syncTick++;
                // Удерживаем ротацию пока кидаем
                player.setYaw(throwYaw);
                player.setPitch(throwPitch);
            }
        }

        // ── Бросок по колёсику ───────────────────────────────────────────────
        if (pendingThrow) {
            pendingThrow = false;
            if (canThrow(player)) {
                throwYaw   = player.getYaw();
                throwPitch = player.getPitch();
                scheduleThrow(mc, player);
            }
        }

        // ── AutoFollow: бросок за вражеским перлом ───────────────────────────
        if (!autoFollowSetting.getValue()) return;
        if (!canThrow(player)) return;

        for (var ent : mc.world.getEntities()) {
            if (!(ent instanceof EnderPearlEntity pearl)) continue;
            if (pearl.getId() == lastEnemyPearlId) continue;
            if (pearl.getId() == ourLastPearlId)   continue;
            // Перл не наш — считаем вражеским
            if (pearl.getOwner() == player)        continue;

            BlockPos landing = traceTrajectory(
                    pearl.getX(), pearl.getY(), pearl.getZ(),
                    pearl.getVelocity().x, pearl.getVelocity().y, pearl.getVelocity().z, mc
            );

            if (landing == null) continue;

            // Не кидаем если перл летит прямо в нас
            if (player.getPos().distanceTo(Vec3d.ofCenter(landing)) < 9) continue;

            lastEnemyPearlId = pearl.getId();
            followTarget     = landing;

            // Вычисляем углы до точки приземления
            throwPitch = -(float) Math.toDegrees(calcThrowPitch(mc, landing));
            throwYaw   = (float) Math.toDegrees(Math.atan2(
                    landing.getZ() + 0.5 - player.getZ(),
                    landing.getX() + 0.5 - player.getX()
            )) - 90f;

            if (Float.isNaN(throwPitch)) continue;

            // Проверяем что траектория достигает цели
            BlockPos traced = checkOurTrajectory(mc, throwYaw, throwPitch);
            if (traced == null || landing.getSquaredDistance(traced) > 36) continue;

            syncTick  = 0;
            postAction = null;
            scheduleThrow(mc, player);
        }
    }

    // ─── Логика броска ──────────────────────────────────────────────────────────

    private void scheduleThrow(MinecraftClient mc, ClientPlayerEntity player) {
        lastThrowTime = System.currentTimeMillis();
        syncTick = 0;

        // Применяем ротацию
        player.setYaw(throwYaw);
        player.setPitch(throwPitch);

        postAction = () -> {
            int slot    = findPearlSlot(mc);
            int origSlot = player.getInventory().selectedSlot;
            if (slot == -1) return;

            if (slot != origSlot) {
                player.getInventory().selectedSlot = slot;
                mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
            }

            mc.player.networkHandler.sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, 0, player.getYaw(), player.getPitch()));
            mc.player.networkHandler.sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));

            if (slot != origSlot) {
                player.getInventory().selectedSlot = origSlot;
                mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(origSlot));
            }
        };
    }

    // ─── Поиск перла в хотбаре ──────────────────────────────────────────────────

    private int findPearlSlot(MinecraftClient mc) {
        var inv = mc.player.getInventory();
        // Сначала проверяем текущий слот
        if (inv.getStack(inv.selectedSlot).getItem() == Items.ENDER_PEARL)
            return inv.selectedSlot;
        // Ищем в хотбаре 0-8
        for (int i = 0; i < 9; i++)
            if (inv.getStack(i).getItem() == Items.ENDER_PEARL)
                return i;
        return -1;
    }

    // ─── Проверки ───────────────────────────────────────────────────────────────

    private boolean canThrow(ClientPlayerEntity player) {
        if (player.getHealth() < minHealthSetting.getValue().floatValue()) return false;
        if (System.currentTimeMillis() - lastThrowTime < delayMsSetting.getValue()) return false;
        if (postAction != null) return false; // уже в процессе броска
        return findPearlSlot(MinecraftClient.getInstance()) != -1;
    }

    // ─── Физика перла ───────────────────────────────────────────────────────────

    /** Рассчитывает угол броска (pitch в радианах) чтобы попасть в BlockPos. */
    private float calcThrowPitch(MinecraftClient mc, BlockPos bp) {
        ClientPlayerEntity player = mc.player;
        double a = Math.hypot(
                bp.getX() + 0.5 - player.getX(),
                bp.getZ() + 0.5 - player.getZ()
        );
        double y = 6.125 * ((bp.getY() + 1.0) - (player.getY() + player.getEyeHeight(player.getPose())));
        y = 0.05000000074505806 * (0.05000000074505806 * (a * a) + y);
        y = Math.sqrt(9.37890625 - y);
        double d = 3.0625 - y;
        double angle1 = Math.atan2(d * d + y, 0.05000000074505806 * a);
        double angle2 = Math.atan2(d, 0.05000000074505806 * a);
        return (float) Math.min(angle1, angle2);
    }

    /** Трассирует траекторию перла от заданной позиции и возвращает точку приземления. */
    private BlockPos traceTrajectory(double x, double y, double z,
                                     double mx, double my, double mz,
                                     MinecraftClient mc) {
        Vec3d lastPos;
        for (int i = 0; i < 300; i++) {
            lastPos = new Vec3d(x, y, z);
            x += mx; y += my; z += mz;
            mx *= 0.99; my *= 0.99; mz *= 0.99;
            my -= 0.03;
            Vec3d cur = new Vec3d(x, y, z);

            var result = mc.world.raycast(new RaycastContext(
                    lastPos, cur,
                    RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE,
                    mc.player
            ));

            if (result != null && result.getType() == HitResult.Type.BLOCK)
                return ((BlockHitResult) result).getBlockPos();

            // Проверяем коллизию с сущностями
            Box checkBox = new Box(x - 0.3, y - 0.3, z - 0.3, x + 0.3, y + 0.3, z + 0.2);
            for (var ent : mc.world.getEntities()) {
                if (ent instanceof PersistentProjectileEntity) continue;
                if (ent == mc.player) continue;
                if (ent instanceof EnderPearlEntity) continue;
                if (ent.getBoundingBox().intersects(checkBox)) return null;
            }

            if (y <= -65) break;
        }
        return null;
    }

    /** Трассирует нашу траекторию броска по заданным углам — для проверки достижимости цели. */
    private BlockPos checkOurTrajectory(MinecraftClient mc, float yaw, float pitch) {
        if (Float.isNaN(pitch)) return null;
        ClientPlayerEntity player = mc.player;
        float yawR   = (float) Math.toRadians(yaw);
        float pitchR = (float) Math.toRadians(pitch);

        double x  = player.getX() - MathHelper.cos(yawR) * 0.16f;
        double y  = player.getY() + player.getEyeHeight(player.getPose()) - 0.1;
        double z  = player.getZ() - MathHelper.sin(yawR) * 0.16f;

        double mx = -MathHelper.sin(yawR)  * MathHelper.cos(pitchR) * 0.4f;
        double my = -MathHelper.sin(pitchR) * 0.4f;
        double mz =  MathHelper.cos(yawR)  * MathHelper.cos(pitchR) * 0.4f;

        float dist = MathHelper.sqrt((float)(mx*mx + my*my + mz*mz));
        mx /= dist; my /= dist; mz /= dist;
        mx *= 1.5f; my *= 1.5f; mz *= 1.5f;

        if (!player.isOnGround()) my += player.getVelocity().y;

        return traceTrajectory(x, y, z, mx, my, mz, mc);
    }
}
