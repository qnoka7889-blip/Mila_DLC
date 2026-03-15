package com.example.examplemod.Module.imlp;

import com.example.examplemod.Client;
import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.WorldChunk;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

import java.util.*;

public class MiniMap extends Module {

    // ── Настройки ─────────────────────────────────────────────────────────────
    private final Setting<Double>  mapSize    = new Setting<>("Size",      150.0, 60.0, 280.0);
    private final Setting<Double>  mapZoom    = new Setting<>("Zoom",      1.5,   0.5,  5.0);
    private final Setting<Boolean> showPlayer = new Setting<>("Players",   true);
    private final Setting<Boolean> showMobs   = new Setting<>("Mobs",      true);
    private final Setting<Boolean> showWaypts = new Setting<>("Waypoints", true);
    private final Setting<Boolean> rotate     = new Setting<>("Rotate",    true);

    // ── Вейпоинты ─────────────────────────────────────────────────────────────
    public static final List<Waypoint> WAYPOINTS = new ArrayList<>();

    public static class Waypoint {
        public String  name;
        public double  x, y, z;
        public int     color;
        public boolean enabled;

        public Waypoint(String name, double x, double y, double z, int color) {
            this.name = name; this.x = x; this.y = y; this.z = z;
            this.color = color; this.enabled = true;
        }

        public int distance(PlayerEntity p) {
            double dx = p.getX() - x, dz = p.getZ() - z;
            return (int) Math.sqrt(dx * dx + dz * dz);
        }
    }

    // ── Кэш цветов блоков ────────────────────────────────────────────────────
    @SuppressWarnings("serial")
    private static final Map<Long, Integer> COLOR_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(1024, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<Long,Integer> e) { return size() > 8192; }
            }
    );

    private static int blockColor(MinecraftClient mc, int worldX, int worldZ) {
        if (mc.world == null) return rgba(30, 30, 30, 255);
        long key = ((long)(worldX + 30_000_000)) << 32 | ((worldZ + 30_000_000) & 0xFFFFFFFFL);
        Integer cached = COLOR_CACHE.get(key);
        if (cached != null) return cached;
        try {
            WorldChunk chunk = mc.world.getChunk(worldX >> 4, worldZ >> 4);
            int topY = mc.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, worldX, worldZ);
            BlockPos.Mutable pos = new BlockPos.Mutable(worldX, 0, worldZ);
            for (int y = topY - 1; y >= mc.world.getBottomY(); y--) {
                pos.setY(y);
                var state = chunk.getBlockState(pos);
                if (!state.isAir()) {
                    var mc2 = state.getMapColor(mc.world, pos);
                    int rgb = mc2.color;
                    if (rgb == 0) continue;
                    float shade = 0.55f + (float)(y + 64) / 448f * 0.45f;
                    shade = Math.max(0.35f, Math.min(1f, shade));
                    int r = (int)(((rgb >> 16) & 0xFF) * shade);
                    int g = (int)(((rgb >> 8)  & 0xFF) * shade);
                    int b = (int)(( rgb        & 0xFF) * shade);
                    int col = rgba(r, g, b, 255);
                    COLOR_CACHE.put(key, col);
                    return col;
                }
            }
        } catch (Exception ignored) {}
        int fallback = rgba(20, 20, 20, 255);
        COLOR_CACHE.put(key, fallback);
        return fallback;
    }

    // ── Флаги регистрации ─────────────────────────────────────────────────────
    private static boolean registered = false;
    private static int prevB = GLFW.GLFW_RELEASE;
    private static int prevI = GLFW.GLFW_RELEASE;

    public MiniMap() {
        super("MiniMap", GLFW.GLFW_KEY_UNKNOWN, Category.RENDER);
        SettingManager.register(this, mapSize, mapZoom, showPlayer, showMobs, showWaypts, rotate);

        if (!registered) {
            registered = true;

            // ── HUD ───────────────────────────────────────────────────────────
            HudRenderCallback.EVENT.register((ctx, tc) -> {
                for (Module m : Client.modules)
                    if (m instanceof MiniMap mm && mm.isToggled())
                        mm.renderHUD(ctx);
            });

            // ── Маяки в мире ──────────────────────────────────────────────────
            WorldRenderEvents.AFTER_ENTITIES.register(context -> {
                for (Module m : Client.modules)
                    if (m instanceof MiniMap mm && mm.isToggled() && mm.showWaypts.getValue()) {
                        renderBeacons(context);
                        break;
                    }
            });

            // ── Клавиши ───────────────────────────────────────────────────────
            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (mc.player == null || mc.currentScreen != null) return;
                int stateB = GLFW.glfwGetKey(mc.getWindow().getHandle(), GLFW.GLFW_KEY_B);
                if (stateB == GLFW.GLFW_PRESS && prevB == GLFW.GLFW_RELEASE)
                    mc.setScreen(new WaypointAddScreen(mc));
                prevB = stateB;

                int stateI = GLFW.glfwGetKey(mc.getWindow().getHandle(), GLFW.GLFW_KEY_I);
                if (stateI == GLFW.GLFW_PRESS && prevI == GLFW.GLFW_RELEASE) {
                    boolean any = false;
                    for (Module m : Client.modules)
                        if (m instanceof MiniMap mm && mm.isToggled()) { any = true; break; }
                    if (any) mc.setScreen(new WaypointListScreen(mc));
                }
                prevI = stateI;
            });
        }
    }

    @Override public void onEnable()  {}
    @Override public void onDisable() {}
    @Override public void onUpdate()  {}

    // =========================================================================
    //  МАЯКИ В МИРЕ (WorldRenderEvents.AFTER_ENTITIES)
    // =========================================================================
    private static void renderBeacons(WorldRenderContext context) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;

        Camera camera = context.camera();
        Vec3d camPos  = camera.getPos();

        var ms = context.matrixStack();
        if (ms == null) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);

        Tessellator tess = Tessellator.getInstance();

        int bottomY = mc.world.getBottomY();
        // getHeight() = общая высота измерения (384 для оверворлда)
        int topY    = bottomY + mc.world.getHeight() + 16;

        for (Waypoint wp : WAYPOINTS) {
            if (!wp.enabled) continue;
            double dx = wp.x - camPos.x;
            double dy = -camPos.y;
            double dz = wp.z - camPos.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 512) continue;

            // Прозрачность: затухание вблизи игрока
            float alpha = dist < 10 ? (float)(dist / 10.0) : 1.0f;
            alpha = Math.max(0.05f, alpha);

            int cr = (wp.color >> 16) & 0xFF;
            int cg = (wp.color >> 8)  & 0xFF;
            int cb =  wp.color        & 0xFF;

            ms.push();
            ms.translate(dx, dy, dz);
            Matrix4f mat = ms.peek().getPositionMatrix();

            // ── Луч света (4 грани в форме +) ─────────────────────────────
            BufferBuilder buf = tess.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

            float w = 0.12f;
            // Грань по X
            buf.vertex(mat,  w, topY,    0).color(cr, cg, cb, (int)(200 * alpha));
            buf.vertex(mat,  w, bottomY, 0).color(cr, cg, cb, 0);
            buf.vertex(mat, -w, bottomY, 0).color(cr, cg, cb, 0);
            buf.vertex(mat, -w, topY,    0).color(cr, cg, cb, (int)(200 * alpha));
            // Грань по Z
            buf.vertex(mat, 0, topY,     w).color(cr, cg, cb, (int)(200 * alpha));
            buf.vertex(mat, 0, bottomY,  w).color(cr, cg, cb, 0);
            buf.vertex(mat, 0, bottomY, -w).color(cr, cg, cb, 0);
            buf.vertex(mat, 0, topY,    -w).color(cr, cg, cb, (int)(200 * alpha));

            BufferRenderer.drawWithGlobalProgram(buf.end());

            // ── Сфера-иконка на высоте метки ─────────────────────────────
            float beaconY = (float)(wp.y - camPos.y);
            float s = 0.35f;
            BufferBuilder buf2 = tess.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            // Box верх
            buf2.vertex(mat, -s, beaconY+s*2, -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY+s*2, -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY+s*2,  s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, -s, beaconY+s*2,  s).color(cr, cg, cb, (int)(230*alpha));
            // Box низ
            buf2.vertex(mat, -s, beaconY, -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY, -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY,  s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, -s, beaconY,  s).color(cr, cg, cb, (int)(230*alpha));
            // Box передняя грань
            buf2.vertex(mat, -s, beaconY,    -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY,    -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY+s*2,-s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, -s, beaconY+s*2,-s).color(cr, cg, cb, (int)(230*alpha));
            // Box задняя грань
            buf2.vertex(mat, -s, beaconY,    s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY,    s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,  s, beaconY+s*2,s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, -s, beaconY+s*2,s).color(cr, cg, cb, (int)(230*alpha));
            // Box правая грань
            buf2.vertex(mat, s, beaconY,    -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, s, beaconY,     s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, s, beaconY+s*2, s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat, s, beaconY+s*2,-s).color(cr, cg, cb, (int)(230*alpha));
            // Box левая грань
            buf2.vertex(mat,-s, beaconY,    -s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,-s, beaconY,     s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,-s, beaconY+s*2, s).color(cr, cg, cb, (int)(230*alpha));
            buf2.vertex(mat,-s, beaconY+s*2,-s).color(cr, cg, cb, (int)(230*alpha));
            BufferRenderer.drawWithGlobalProgram(buf2.end());

            ms.pop();
        }

        // ── Имена меток: рисуем через VertexConsumerProvider ──────────────────
        // FIX: context.consumers() возвращает VertexConsumerProvider, не Immediate
        // Используем DeferredVertexConsumerProvider для отрисовки текста
        VertexConsumerProvider vcp = context.consumers();
        if (vcp instanceof VertexConsumerProvider.Immediate immediate) {
            for (Waypoint wp : WAYPOINTS) {
                if (!wp.enabled) continue;
                double dx = wp.x - camPos.x;
                double dz = wp.z - camPos.z;
                double dist2D = Math.sqrt(dx * dx + dz * dz);
                if (dist2D > 128) continue;

                float alpha = dist2D < 10 ? (float)(dist2D / 10.0) : 1.0f;
                if (alpha < 0.15f) continue;

                ms.push();
                ms.translate(dx, wp.y + 1.0 - camPos.y, dz);

                float yaw   = camera.getYaw();
                float pitch = camera.getPitch();
                ms.multiply(new Quaternionf().rotateY((float)Math.toRadians(-yaw)));
                ms.multiply(new Quaternionf().rotateX((float)Math.toRadians(pitch)));

                float scale = 0.025f;
                ms.scale(-scale, -scale, scale);

                int dist  = wp.distance(mc.player);
                String label = wp.name + " \u00a77[" + dist + "m]";

                int tw = mc.textRenderer.getWidth(label);
                mc.textRenderer.draw(
                        label,
                        -tw / 2f, 0f,
                        wp.color | (int)(alpha * 0xFF) << 24,
                        false,
                        ms.peek().getPositionMatrix(),
                        immediate,
                        net.minecraft.client.font.TextRenderer.TextLayerType.SEE_THROUGH,
                        rgba(0, 0, 0, (int)(160 * alpha)),
                        0xF000F0
                );
                immediate.draw();
                ms.pop();
            }
        }

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    // =========================================================================
    //  HUD: КРУГЛАЯ МИНИКАРТА
    // =========================================================================
    private void renderHUD(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.world == null) return;

        int radius  = mapSize.getValue().intValue() / 2;
        int centerX = 12 + radius;
        int centerY = 12 + radius;
        double zoom    = mapZoom.getValue();
        float  yaw     = mc.player.getYaw();
        double playerX = mc.player.getX();
        double playerZ = mc.player.getZ();

        var ms = ctx.getMatrices();

        // ── 1. Фон круга ──────────────────────────────────────────────────────
        ms.push();
        ms.translate(centerX, centerY, 0);
        int bgColor = rgba(12, 12, 22, 215);
        for (int dy = -radius; dy <= radius; dy++) {
            int span = (int) Math.sqrt((double) radius * radius - (double) dy * dy);
            ctx.fill(-span, dy, span, dy + 1, bgColor);
        }
        ms.pop();

        // ── 2. Карта (terrain + entities) ────────────────────────────────────
        RenderSystem.enableScissor(
                centerX - radius,
                mc.getWindow().getHeight() - (centerY + radius),
                radius * 2, radius * 2
        );

        ms.push();
        ms.translate(centerX, centerY, 0);

        if (rotate.getValue()) {
            ms.multiply(new Quaternionf().rotateZ((float) Math.toRadians(yaw)));
        }

        int blockRadius = (int)(radius / zoom);
        int step = Math.max(1, blockRadius / 110);

        // Рисуем только в круге (по расстоянию)
        for (int bz = -blockRadius; bz <= blockRadius; bz += step) {
            int maxBX = (int) Math.sqrt((double) blockRadius * blockRadius - (double) bz * bz);
            for (int bx = -maxBX; bx <= maxBX; bx += step) {
                int wx = (int)(playerX + bx);
                int wz = (int)(playerZ + bz);
                int color = blockColor(mc, wx, wz);
                int sx1 = (int)(bx * zoom);
                int sz1 = (int)(bz * zoom);
                int sx2 = sx1 + Math.max(1, (int)(step * zoom) + 1);
                int sz2 = sz1 + Math.max(1, (int)(step * zoom) + 1);
                ctx.fill(sx1, sz1, sx2, sz2, color);
            }
        }

        // ── Сетка (опционально, небольшая) ────────────────────────────────────
        // Рисуем лёгкую сетку каждые 16 блоков (границы чанков)
        {
            int chunkOffX = (int)(playerX) & 15;
            int chunkOffZ = (int)(playerZ) & 15;
            for (int line = -blockRadius; line <= blockRadius; line += 16) {
                int sx = (int)((line - chunkOffX) * zoom);
                int sz = (int)((line - chunkOffZ) * zoom);
                if (Math.abs(sx) <= radius)
                    ctx.fill(sx, -radius, sx + 1, radius, rgba(0, 0, 0, 18));
                if (Math.abs(sz) <= radius)
                    ctx.fill(-radius, sz, radius, sz + 1, rgba(0, 0, 0, 18));
            }
        }

        // ── Вейпоинты ─────────────────────────────────────────────────────────
        if (showWaypts.getValue()) {
            for (Waypoint wp : WAYPOINTS) {
                if (!wp.enabled) continue;
                double dx = (wp.x - playerX) * zoom;
                double dz = (wp.z - playerZ) * zoom;
                // Клип по кругу
                if (dx * dx + dz * dz > (double)(radius - 6) * (radius - 6)) {
                    // Рисуем на краю, если далеко
                    double angle = Math.atan2(dz, dx);
                    dx = (radius - 6) * Math.cos(angle);
                    dz = (radius - 6) * Math.sin(angle);
                }
                int ipx = (int) dx, ipz = (int) dz;
                // Ромб ◆
                ctx.fill(ipx,     ipz - 3, ipx + 1, ipz - 2, wp.color);
                ctx.fill(ipx - 1, ipz - 2, ipx + 2, ipz - 1, wp.color);
                ctx.fill(ipx - 2, ipz - 1, ipx + 3, ipz,     wp.color);
                ctx.fill(ipx - 1, ipz,     ipx + 2, ipz + 1, wp.color);
                ctx.fill(ipx,     ipz + 1, ipx + 1, ipz + 2, wp.color);
                // Имя только если на карте
                if ((int)dx == ipx && Math.abs(dx) < radius - 16) {
                    ctx.drawText(mc.textRenderer, wp.name, ipx + 5, ipz - 4, wp.color, true);
                }
            }
        }

        // ── Другие игроки ─────────────────────────────────────────────────────
        if (showPlayer.getValue()) {
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player) continue;
                double dx = (p.getX() - playerX) * zoom;
                double dz = (p.getZ() - playerZ) * zoom;
                if (dx * dx + dz * dz > (double)(radius - 4) * (radius - 4)) continue;
                int ipx = (int) dx, ipz = (int) dz;
                ctx.fill(ipx - 2, ipz - 2, ipx + 2, ipz + 2, rgba(255, 220, 0, 255));
                ctx.fill(ipx - 1, ipz - 1, ipx + 1, ipz + 1, rgba(255, 255, 150, 255));
            }
        }

        // ── Мобы ──────────────────────────────────────────────────────────────
        if (showMobs.getValue()) {
            for (Entity ent : mc.world.getEntities()) {
                if (!(ent instanceof MobEntity)) continue;
                double dx = (ent.getX() - playerX) * zoom;
                double dz = (ent.getZ() - playerZ) * zoom;
                if (dx * dx + dz * dz > (double)(radius - 4) * (radius - 4)) continue;
                int ipx = (int) dx, ipz = (int) dz;
                ctx.fill(ipx - 2, ipz - 2, ipx + 2, ipz + 2, rgba(255, 50, 50, 255));
            }
        }

        // ── Стрелка игрока ────────────────────────────────────────────────────
        drawPlayerArrow(ctx, 0, 0, rotate.getValue() ? 0f : yaw);

        ms.pop();
        RenderSystem.disableScissor();

        // ── 3. Кольцо рамки + компас ─────────────────────────────────────────
        ms.push();
        ms.translate(centerX, centerY, 0);

        // Внешнее кольцо (2px)
        int ringOuter = radius + 1;
        int ringInner = radius - 1;
        for (int dy = -ringOuter; dy <= ringOuter; dy++) {
            double inner = Math.sqrt(Math.max(0.0, (double)ringInner * ringInner - (double)dy * dy));
            double outer = Math.sqrt(Math.max(0.0, (double)ringOuter * ringOuter - (double)dy * dy));
            int iInner = (int) inner, iOuter = (int) outer;
            ctx.fill(-iOuter, dy, -iInner, dy + 1, rgba(130, 80, 255, 255));
            ctx.fill( iInner, dy,  iOuter, dy + 1, rgba(130, 80, 255, 255));
        }

        // Второе кольцо (блик)
        int glowOuter = radius + 3;
        int glowInner = radius + 1;
        for (int dy = -glowOuter; dy <= glowOuter; dy++) {
            double inner = Math.sqrt(Math.max(0.0, (double)glowInner * glowInner - (double)dy * dy));
            double outer = Math.sqrt(Math.max(0.0, (double)glowOuter * glowOuter - (double)dy * dy));
            int iInner = (int) inner, iOuter = (int) outer;
            ctx.fill(-iOuter, dy, -iInner, dy + 1, rgba(80, 40, 180, 120));
            ctx.fill( iInner, dy,  iOuter, dy + 1, rgba(80, 40, 180, 120));
        }

        // ── Компас ────────────────────────────────────────────────────────────
        // Вычисляем позиции букв с учётом поворота карты
        double radYaw = rotate.getValue() ? 0.0 : Math.toRadians(yaw);

        int compassR = radius + 11;
        String[] dirs  = {"N", "E", "S", "W"};
        int[]    dColors = {rgba(255, 80, 80, 255), rgba(200,200,200,255), rgba(200,200,200,255), rgba(200,200,200,255)};
        for (int i = 0; i < 4; i++) {
            double angle = radYaw + i * Math.PI / 2.0;
            int lx = (int)(compassR * Math.sin(angle));
            int lz = (int)(-compassR * Math.cos(angle));
            int tw = mc.textRenderer.getWidth(dirs[i]);
            ctx.drawText(mc.textRenderer, dirs[i], lx - tw/2, lz - 4, dColors[i], true);
        }

        ms.pop();

        // ── 4. Текст под картой ───────────────────────────────────────────────
        int belowY = centerY + radius + 8;
        String coords = String.format("X:%-6d Y:%-4d Z:%-6d",
                (int) playerX, (int) mc.player.getY(), (int) playerZ);
        ctx.drawText(mc.textRenderer, coords, 12, belowY, rgba(200, 200, 220, 255), true);

        // ── 5. Список ближних меток под координатами ──────────────────────────
        if (showWaypts.getValue()) {
            int wy = belowY + 11;
            for (Waypoint wp : WAYPOINTS) {
                if (!wp.enabled) continue;
                int dist = wp.distance(mc.player);
                if (dist > 2000) continue;
                ctx.drawText(mc.textRenderer, "\u25C6 " + wp.name + " " + dist + "m", 12, wy, wp.color, true);
                wy += 10;
            }
        }
    }

    // ── Стрелка игрока ────────────────────────────────────────────────────────
    private void drawPlayerArrow(DrawContext ctx, int x, int y, float yaw) {
        // Если карта не вращается — поворачиваем стрелку вручную
        if (yaw != 0f) {
            var ms = ctx.getMatrices();
            ms.push();
            ms.multiply(new Quaternionf().rotateZ((float) Math.toRadians(yaw)));
            drawArrowShape(ctx, x, y);
            ms.pop();
        } else {
            drawArrowShape(ctx, x, y);
        }
    }

    private void drawArrowShape(DrawContext ctx, int x, int y) {
        // Тело
        ctx.fill(x - 1, y - 5, x + 1, y + 4, rgba(255, 255, 255, 255));
        // Наконечник (голова)
        ctx.fill(x - 3, y - 3, x + 3, y - 5, rgba(255, 255, 255, 255));
        ctx.fill(x - 2, y - 2, x + 2, y - 3, rgba(200, 200, 200, 200));
    }

    // =========================================================================
    //  ЭКРАН ДОБАВЛЕНИЯ МЕТКИ — стиль ClickGUI
    // =========================================================================
    public static class WaypointAddScreen extends Screen {

        private final MinecraftClient mc;
        private String  inputName     = "";
        private boolean nameFocus     = true;
        private int     selectedColor = 0;

        private static final int ACCENT    = rgba(130, 80, 255, 255);
        private static final int COL_TEXT  = rgba(220, 220, 235, 255);
        private static final int COL_DIM   = rgba(130, 130, 155, 255);
        private static final int COL_DIV   = rgba(40,  40,  65,  255);
        private static final int COL_GREEN = rgba(50,  200, 80,  255);
        private static final int COL_RED   = rgba(200, 60,  60,  255);
        private static final int COL_BG    = rgba(14,  14,  24,  252);
        private static final int COL_CARD  = rgba(22,  22,  36,  255);

        private static final int[] COLORS = {
                rgba(255, 80,  80,  255),
                rgba(80,  220, 80,  255),
                rgba(80,  130, 255, 255),
                rgba(255, 230, 60,  255),
                rgba(255, 140, 40,  255),
                rgba(180, 80,  255, 255),
                rgba(60,  230, 230, 255),
                rgba(255, 255, 255, 255),
                rgba(255, 100, 180, 255),
                rgba(100, 255, 180, 255),
        };
        private static final String[] COLOR_NAMES = {
                "Red", "Green", "Blue", "Yellow", "Orange",
                "Purple", "Cyan", "White", "Pink", "Mint"
        };

        public WaypointAddScreen(MinecraftClient mc) {
            super(Text.literal("New Waypoint"));
            this.mc = mc;
        }

        @Override protected void init() {}
        @Override public boolean shouldPause() { return false; }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            ctx.fill(0, 0, width, height, rgba(0, 0, 0, 140));

            int ww = 320, wh = 230;
            int wx = (width - ww) / 2, wy = (height - wh) / 2;

            // Тень
            for (int i = 8; i > 0; i--) ctx.fill(wx-i, wy-i, wx+ww+i, wy+wh+i, rgba(0,0,0,(int)(55.0*(8-i+1)/8)));

            // Фон + акценты
            ctx.fill(wx, wy, wx+ww, wy+wh, COL_BG);
            ctx.fill(wx, wy, wx+ww, wy+2,  ACCENT);
            ctx.fill(wx, wy, wx+3,  wy+wh, ACCENT);
            ctx.fill(wx, wy, wx+ww, wy+26, rgba(r(ACCENT), g(ACCENT), b(ACCENT), 28));

            // Заголовок
            dt(ctx, "\u2726 New Waypoint", wx+10, wy+8, ACCENT);
            assert mc.player != null;
            String pos = String.format("X:%d Y:%d Z:%d", (int)mc.player.getX(), (int)mc.player.getY(), (int)mc.player.getZ());
            ctx.drawText(mc.textRenderer, pos, wx+ww-mc.textRenderer.getWidth(pos)-8, wy+8, COL_DIM, true);
            ctx.fill(wx+8, wy+26, wx+ww-8, wy+27, COL_DIV);

            // Поле имени
            int cy = wy + 34;
            dt(ctx, "Name:", wx+10, cy, COL_DIM);
            cy += 12;
            ctx.fill(wx+7, cy-1, wx+ww-7, cy+17, nameFocus ? ACCENT : COL_DIV);
            ctx.fill(wx+8, cy,   wx+ww-8, cy+16, rgba(18,18,32,255));
            ctx.drawText(mc.textRenderer, inputName + (nameFocus ? "\u258C" : ""), wx+13, cy+4, COL_TEXT, true);
            cy += 22;

            // Цвет
            dt(ctx, "Color:", wx+10, cy, COL_DIM);
            cy += 12;
            int dotSize = 20, dotGap = 4;
            int totalW = COLORS.length * (dotSize + dotGap) - dotGap;
            int startX = wx + (ww - totalW) / 2;
            for (int i = 0; i < COLORS.length; i++) {
                int dx = startX + i*(dotSize+dotGap), dy = cy;
                ctx.fill(dx, dy, dx+dotSize, dy+dotSize, COLORS[i]);
                if (i == selectedColor) {
                    ctx.fill(dx-2, dy-2, dx+dotSize+2, dy-1,            rgba(255,255,255,255));
                    ctx.fill(dx-2, dy+dotSize+1, dx+dotSize+2, dy+dotSize+2, rgba(255,255,255,255));
                    ctx.fill(dx-2, dy-2, dx-1, dy+dotSize+2,             rgba(255,255,255,255));
                    ctx.fill(dx+dotSize+1, dy-2, dx+dotSize+2, dy+dotSize+2, rgba(255,255,255,255));
                } else if (mx>=dx && mx<=dx+dotSize && my>=dy && my<=dy+dotSize) {
                    ctx.fill(dx-1, dy-1, dx+dotSize+1, dy+dotSize+1, rgba(255,255,255,40));
                }
                if (mx>=dx && mx<=dx+dotSize && my>=dy && my<=dy+dotSize) {
                    int tw = mc.textRenderer.getWidth(COLOR_NAMES[i])+6;
                    ctx.fill(dx, dy-13, dx+tw, dy-1, rgba(10,10,20,220));
                    dt(ctx, COLOR_NAMES[i], dx+3, dy-11, COL_TEXT);
                }
            }
            cy += dotSize + 8;

            // Предпросмотр
            ctx.fill(wx+8, cy, wx+ww-8, cy+22, COL_CARD);
            ctx.fill(wx+8, cy, wx+11, cy+22, COLORS[selectedColor]);
            ctx.fill(wx+11, cy, wx+ww-8, cy+22, rgba(r(COLORS[selectedColor]), g(COLORS[selectedColor]), b(COLORS[selectedColor]), 15));
            ctx.drawText(mc.textRenderer, "\u25C6", wx+15, cy+7, COLORS[selectedColor], true);
            ctx.drawText(mc.textRenderer, inputName.isEmpty() ? "Waypoint" : inputName, wx+27, cy+7, COL_TEXT, true);
            cy += 28;

            // Кнопки
            int btnH = 18, halfW = (ww - 24) / 2;
            boolean hovA = mx>=wx+8 && mx<=wx+8+halfW && my>=cy && my<=cy+btnH;
            ctx.fill(wx+8, cy, wx+8+halfW, cy+btnH, hovA ? rgba(50,200,80,60) : rgba(20,20,38,255));
            ctx.fill(wx+8, cy, wx+8+halfW, cy+1, COL_GREEN);
            ctx.fill(wx+8, cy, wx+9, cy+btnH, COL_GREEN);
            dtc(ctx, "\u2713 Create", wx+8+halfW/2, cy+5, COL_GREEN);

            int b2x = wx+8+halfW+8;
            boolean hovC = mx>=b2x && mx<=b2x+halfW && my>=cy && my<=cy+btnH;
            ctx.fill(b2x, cy, b2x+halfW, cy+btnH, hovC ? rgba(200,60,60,60) : rgba(20,20,38,255));
            ctx.fill(b2x, cy, b2x+halfW, cy+1, COL_RED);
            ctx.fill(b2x, cy, b2x+1, cy+btnH, COL_RED);
            dtc(ctx, "\u2717 Cancel", b2x+halfW/2, cy+5, COL_RED);

            dtc(ctx, "Enter \u2014 create  |  Esc \u2014 close", wx+ww/2, wy+wh-11, rgba(60,60,80,255));

            super.render(ctx, mx, my, delta);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int btn) {
            int x=(int)mx, y=(int)my, ww=320;
            int wx=(width-ww)/2, wy=(height-230)/2;
            int cy = wy+46;
            if (x>=wx+9 && x<=wx+ww-9 && y>=cy && y<=cy+16) { nameFocus=true; return true; }
            nameFocus=false;
            cy+=38;
            int dotSize=20, dotGap=4, totalW=COLORS.length*(dotSize+dotGap)-dotGap;
            int startX=wx+(ww-totalW)/2;
            for (int i=0;i<COLORS.length;i++) {
                int dx=startX+i*(dotSize+dotGap);
                if (x>=dx && x<=dx+dotSize && y>=cy && y<=cy+dotSize) { selectedColor=i; return true; }
            }
            cy+=dotSize+36;
            int btnH=18,halfW=(ww-24)/2;
            if (x>=wx+8&&x<=wx+8+halfW&&y>=cy&&y<=cy+btnH){addWaypoint();return true;}
            int b2x=wx+8+halfW+8;
            if (x>=b2x&&x<=b2x+halfW&&y>=cy&&y<=cy+btnH){mc.setScreen(null);return true;}
            return super.mouseClicked(mx,my,btn);
        }

        @Override public boolean keyPressed(int key, int scan, int mods) {
            if (key==GLFW.GLFW_KEY_ESCAPE){mc.setScreen(null);return true;}
            if (key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){addWaypoint();return true;}
            if (nameFocus&&key==GLFW.GLFW_KEY_BACKSPACE&&!inputName.isEmpty()){inputName=inputName.substring(0,inputName.length()-1);return true;}
            return super.keyPressed(key,scan,mods);
        }
        @Override public boolean charTyped(char c, int mods) {
            if (nameFocus&&c>=32){inputName+=c;return true;}
            return super.charTyped(c,mods);
        }
        private void addWaypoint() {
            if (mc.player==null) return;
            String name=inputName.isEmpty()?"Waypoint "+(WAYPOINTS.size()+1):inputName;
            WAYPOINTS.add(new Waypoint(name,mc.player.getX(),mc.player.getY(),mc.player.getZ(),COLORS[selectedColor]));
            mc.setScreen(null);
        }

        private void dt(DrawContext ctx,String t,int x,int y,int c){ctx.drawText(mc.textRenderer,t,x,y,c,true);}
        private void dtc(DrawContext ctx,String t,int cx,int y,int c){ctx.drawText(mc.textRenderer,t,cx-mc.textRenderer.getWidth(t)/2,y,c,true);}
    }

    // =========================================================================
    //  ЭКРАН СПИСКА МЕТОК — стиль ClickGUI
    // =========================================================================
    public static class WaypointListScreen extends Screen {

        private final MinecraftClient mc;
        private String deleteConfirm = null;

        private static final int ACCENT    = rgba(130, 80, 255, 255);
        private static final int COL_TEXT  = rgba(220, 220, 235, 255);
        private static final int COL_DIM   = rgba(130, 130, 155, 255);
        private static final int COL_DIV   = rgba(40,  40,  65,  255);
        private static final int COL_GREEN = rgba(50,  200, 80,  255);
        private static final int COL_RED   = rgba(200, 60,  60,  255);
        private static final int COL_BG    = rgba(14,  14,  24,  252);
        private static final int COL_CARD  = rgba(22,  22,  36,  255);
        private static final int COL_HOV   = rgba(28,  28,  46,  255);

        public WaypointListScreen(MinecraftClient mc) {
            super(Text.literal("Waypoints"));
            this.mc = mc;
        }

        @Override protected void init() {}
        @Override public boolean shouldPause() { return false; }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            ctx.fill(0, 0, width, height, rgba(0, 0, 0, 140));

            int ww = 440;
            int wh = WAYPOINTS.isEmpty() ? 90 : Math.min(WAYPOINTS.size()*30+72, height-60);
            if (wh < 90) wh = 90;
            int wx = (width-ww)/2, wy = (height-wh)/2;

            for (int i=8;i>0;i--) ctx.fill(wx-i,wy-i,wx+ww+i,wy+wh+i,rgba(0,0,0,(int)(55.0*(8-i+1)/8)));

            ctx.fill(wx, wy, wx+ww, wy+wh, COL_BG);
            ctx.fill(wx, wy, wx+ww, wy+2,  ACCENT);
            ctx.fill(wx, wy, wx+3,  wy+wh, ACCENT);
            ctx.fill(wx, wy, wx+ww, wy+26, rgba(r(ACCENT), g(ACCENT), b(ACCENT), 28));

            dt(ctx, "\u2726 Waypoints ("+WAYPOINTS.size()+")", wx+10, wy+8, ACCENT);

            // Кнопка + New
            int addW=76,addH=16,addX=wx+ww-addW-8,addY=wy+5;
            boolean addHov=mx>=addX&&mx<=addX+addW&&my>=addY&&my<=addY+addH;
            ctx.fill(addX,addY,addX+addW,addY+addH,addHov?rgba(50,200,80,50):rgba(20,20,38,255));
            ctx.fill(addX,addY,addX+addW,addY+1,COL_GREEN);
            ctx.fill(addX,addY,addX+1,addY+addH,COL_GREEN);
            dtc(ctx,"+ New",addX+addW/2,addY+4,COL_GREEN);

            ctx.fill(wx+8, wy+26, wx+ww-8, wy+27, COL_DIV);

            if (WAYPOINTS.isEmpty()) {
                dtc(ctx, "No waypoints. Press B to add.", wx+ww/2, wy+wh/2-4, COL_DIM);
            } else {
                int row = wy + 32;
                for (int i = 0; i < WAYPOINTS.size(); i++) {
                    Waypoint wp = WAYPOINTS.get(i);
                    boolean rowHov = mx>=wx+6 && mx<=wx+ww-6 && my>=row && my<=row+24;

                    ctx.fill(wx+6, row, wx+ww-6, row+24, rowHov ? COL_HOV : COL_CARD);
                    ctx.fill(wx+6, row, wx+9, row+24, wp.enabled ? wp.color : rgba(70,70,90,255));

                    // Иконка + имя + координаты
                    ctx.drawText(mc.textRenderer, "\u25C6", wx+13, row+8, wp.enabled ? wp.color : rgba(90,90,110,255), true);
                    ctx.drawText(mc.textRenderer, wp.name, wx+25, row+5, wp.enabled ? COL_TEXT : COL_DIM, true);
                    String coords = String.format("%.0f / %.0f / %.0f", wp.x, wp.y, wp.z);
                    ctx.drawText(mc.textRenderer, coords, wx+25, row+15, rgba(80,80,110,255), true);

                    // Дистанция
                    if (mc.player != null) {
                        String dist = wp.distance(mc.player)+"m";
                        ctx.drawText(mc.textRenderer, dist, wx+180, row+8, COL_DIM, true);
                    }

                    // Кнопка Toggle
                    int tbW=60,tbH=16,tbX=wx+ww-6-60-66-6,tbY=row+4;
                    boolean tHov=mx>=tbX&&mx<=tbX+tbW&&my>=tbY&&my<=tbY+tbH;
                    int tCol=wp.enabled?COL_GREEN:rgba(100,100,120,255);
                    ctx.fill(tbX,tbY,tbX+tbW,tbY+tbH,tHov?rgba(r(tCol),g(tCol),b(tCol),40):rgba(18,18,32,255));
                    ctx.fill(tbX,tbY,tbX+tbW,tbY+1,tCol);
                    ctx.fill(tbX,tbY,tbX+1,tbY+tbH,tCol);
                    dtc(ctx,wp.enabled?"\u25CF Enabled":"\u25CB Disabled",tbX+tbW/2,tbY+4,tCol);

                    // Кнопка Delete
                    boolean isConf = wp.name.equals(deleteConfirm);
                    int dbW=60,dbH=16,dbX=wx+ww-6-dbW-4,dbY=row+4;
                    boolean dHov=mx>=dbX&&mx<=dbX+dbW&&my>=dbY&&my<=dbY+dbH;
                    int dCol=isConf?rgba(255,80,40,255):COL_RED;
                    ctx.fill(dbX,dbY,dbX+dbW,dbY+dbH,dHov?rgba(r(dCol),g(dCol),b(dCol),50):rgba(18,18,32,255));
                    ctx.fill(dbX,dbY,dbX+dbW,dbY+1,dCol);
                    ctx.fill(dbX,dbY,dbX+1,dbY+dbH,dCol);
                    dtc(ctx,isConf?"\u26A0 Sure?":"\u2717 Delete",dbX+dbW/2,dbY+4,dCol);

                    row += 28;
                }
            }

            ctx.fill(wx+8, wy+wh-18, wx+ww-8, wy+wh-17, COL_DIV);
            dtc(ctx,"B \u2014 new waypoint  |  Esc \u2014 close",wx+ww/2,wy+wh-13,rgba(60,60,80,255));

            super.render(ctx, mx, my, delta);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int btn) {
            int x=(int)mx, y=(int)my, ww=440;
            int wh=WAYPOINTS.isEmpty()?90:Math.min(WAYPOINTS.size()*30+72,height-60);
            if (wh<90) wh=90;
            int wx=(width-ww)/2, wy=(height-wh)/2;

            int addW=76,addH=16,addX=wx+ww-addW-8,addY=wy+5;
            if (x>=addX&&x<=addX+addW&&y>=addY&&y<=addY+addH){mc.setScreen(new WaypointAddScreen(mc));return true;}

            int row=wy+32;
            for (int i=0;i<WAYPOINTS.size();i++) {
                Waypoint wp=WAYPOINTS.get(i);
                int tbW=60,tbH=16,tbX=wx+ww-6-60-66-6,tbY=row+4;
                if (x>=tbX&&x<=tbX+tbW&&y>=tbY&&y<=tbY+tbH){wp.enabled=!wp.enabled;deleteConfirm=null;return true;}
                int dbW=60,dbH=16,dbX=wx+ww-6-dbW-4,dbY=row+4;
                if (x>=dbX&&x<=dbX+dbW&&y>=dbY&&y<=dbY+dbH){
                    if (wp.name.equals(deleteConfirm)){WAYPOINTS.remove(i);deleteConfirm=null;}
                    else deleteConfirm=wp.name;
                    return true;
                }
                row+=28;
            }
            deleteConfirm=null;
            return super.mouseClicked(mx,my,btn);
        }

        @Override public boolean keyPressed(int key, int scan, int mods) {
            if (key==GLFW.GLFW_KEY_ESCAPE){mc.setScreen(null);return true;}
            if (key==GLFW.GLFW_KEY_B){mc.setScreen(new WaypointAddScreen(mc));return true;}
            return super.keyPressed(key,scan,mods);
        }

        private void dt(DrawContext ctx,String t,int x,int y,int c){ctx.drawText(mc.textRenderer,t,x,y,c,true);}
        private void dtc(DrawContext ctx,String t,int cx,int y,int c){ctx.drawText(mc.textRenderer,t,cx-mc.textRenderer.getWidth(t)/2,y,c,true);}
    }

    // ── Цветовые утилиты ─────────────────────────────────────────────────────
    private static int rgba(int r, int g, int b, int a) { return (a<<24)|(r<<16)|(g<<8)|b; }
    private static int r(int c) { return (c>>16)&0xFF; }
    private static int g(int c) { return (c>>8) &0xFF; }
    private static int b(int c) { return  c     &0xFF; }
}