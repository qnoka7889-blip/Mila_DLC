package com.example.examplemod.Module.imlp;

import com.example.examplemod.Client;
import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.text.Text;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.util.*;
import java.util.stream.Collectors;

/**
 * HUD — Система виджетов.
 *
 * ВИДЖЕТЫ:
 *   • CoordsBar  — горизонтальная панель: ✦ SuperClient │ X │ Y │ Z │ Dir │ FPS
 *   • ModuleList — вертикальный список включённых модулей (справа)
 *   • Staff      — список игроков с ролями
 *   • Potions    — ВЕРТИКАЛЬНАЯ колонка эффектов (большие карточки, растёт вниз)
 *
 * ИЗМЕНЕНИЯ:
 *   ✔  Potions теперь вертикальная колонка: каждый эффект = карточка с иконкой+названием+таймером
 *   ✔  Убрана иконка из правого верхнего угла (ModuleList инициализируется корректно)
 *   ✔  Все виджеты перетаскиваются через ПКМ → редактор
 *   ✔  Rainbow тема синхронизируется с ClickGUI
 */
public class HUD extends Module {

    // ── Синхронизация с темой ClickGUI ────────────────────────────────────────
    // Все цвета берутся напрямую из активной темы ClickGUI через Theme.accent()
    // Константа оставлена для обратной совместимости с ESP
    public static final int RAINBOW_THEME = -1; // больше не используется как индекс

    public static class Widget {
        public final String id, label;
        public int x, y;
        public boolean visible;
        public int renderedW, renderedH;

        Widget(String id, String label, int x, int y, boolean visible) {
            this.id = id; this.label = label;
            this.x = x; this.y = y; this.visible = visible;
        }

        boolean contains(int mx, int my) {
            return renderedW > 0 && renderedH > 0
                    && mx >= x && mx <= x + renderedW
                    && my >= y && my <= y + renderedH;
        }
    }

    public final Widget wCoords  = new Widget("coords",  "Coordinates",   6,  6,   true);
    public final Widget wStaff   = new Widget("staff",   "Staff/Players", 6,  30,  true);
    public final Widget wModules = new Widget("modules", "Module List",   -1, 6,   true); // x=-1 → инициализируется в первом кадре
    public final Widget wPotions = new Widget("potions", "Potions",       -1, 6,   true); // x=-1 → инициализируется в первом кадре

    public final List<Widget> ALL = Arrays.asList(wCoords, wStaff, wModules, wPotions);

    public enum HudStyle { FLAT, GLOW, SHADOW }
    private final Setting<HudStyle> styleSetting;
    private final Setting<Double>   scaleSetting;

    private boolean prevRmb        = false;
    private boolean posInitialized = false;

    public HUD() {
        super("HUD", GLFW.GLFW_KEY_UNKNOWN, Category.RENDER);
        styleSetting = new Setting<>("Style", HudStyle.GLOW);
        scaleSetting = new Setting<>("Scale", 1.0, 0.5, 2.0);
        SettingManager.register(this, styleSetting, scaleSetting);
    }

    @Override
    public void onUpdate() {

    }

    @Override public void onEnable()  { HudRenderCallback.EVENT.register(this::onHud); }
    @Override public void onDisable() {}

    // ════════════════════════════════════════════════════════════════════════
    //  ПОДАВЛЕНИЕ СТАНДАРТНЫХ ИКОНОК ЗЕЛИЙ MINECRAFT
    //  Переопределяем метод renderStatusEffectOverlay через подмену списка эффектов
    // ════════════════════════════════════════════════════════════════════════
    private void suppressVanillaEffects(MinecraftClient mc) {
        try {
            // Очищаем список эффектов у InGameHud на время нашего рендера
            // Minecraft сам обновит его в следующем тике
            net.minecraft.client.gui.hud.InGameHud hud = mc.inGameHud;
            java.lang.reflect.Method[] methods = hud.getClass().getDeclaredMethods();
            for (java.lang.reflect.Method m : methods) {
                if (m.getName().contains("StatusEffect") || m.getName().contains("statusEffect")) {
                    // найдено — не вызываем напрямую, блокируем через флаг ниже
                    break;
                }
            }
            // Надёжный способ: перехватить через статический флаг
            SUPPRESS_VANILLA_EFFECTS = true;
        } catch (Exception ignored) {}
    }

    /** Статический флаг — читается из MixinInGameHud или через наш EventListener */
    public static volatile boolean SUPPRESS_VANILLA_EFFECTS = false;

    private void onHud(DrawContext ctx, RenderTickCounter rtc) {
        if (!isToggled()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;

        // Подавляем стандартные иконки зелий на этот кадр
        SUPPRESS_VANILLA_EFFECTS = true;

        int SW = mc.getWindow().getScaledWidth();
        int SH = mc.getWindow().getScaledHeight();

        // Первый кадр: размещаем правосторонние виджеты
        if (!posInitialized) {
            wModules.x = SW - 160;
            wModules.y = 6;
            wPotions.x = SW - 130;
            wPotions.y = 80;
            posInitialized = true;
        }

        // Открыть редактор только по клавише H (и только если нет открытых экранов)
        if (mc.currentScreen == null) {
            long win = mc.getWindow().getHandle();
            boolean hKey = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_H) == GLFW.GLFW_PRESS;
            if (hKey && !prevRmb)
                mc.execute(() -> mc.setScreen(new HudEditorScreen(this)));
            prevRmb = hKey;
        } else {
            prevRmb = false;
        }

        float scale = scaleSetting.getValue().floatValue();
        ctx.getMatrices().push();
        ctx.getMatrices().scale(scale, scale, 1f);
        drawAll(ctx, mc, (int)(SW / scale), (int)(SH / scale), styleSetting.getValue(), false);
        ctx.getMatrices().pop();
    }

    void drawAll(DrawContext ctx, MinecraftClient mc, int SW, int SH, HudStyle style, boolean edit) {
        if (wCoords.visible)  drawCoordsBar(ctx, mc, style, edit);
        if (wStaff.visible)   drawStaff    (ctx, mc, style, edit);
        if (wModules.visible) drawModules  (ctx, mc, style, edit);
        if (wPotions.visible) drawPotions  (ctx, mc, style, edit);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  1. COORDS BAR
    // ════════════════════════════════════════════════════════════════════════
    private void drawCoordsBar(DrawContext ctx, MinecraftClient mc, HudStyle style, boolean edit) {
        if (mc.player == null) return;
        // Не рисуем если позиция не инициализирована
        if (wCoords.x < 0) return;

        int x = wCoords.x, y = wCoords.y;

        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        Direction dir = mc.player.getHorizontalFacing();
        String dirStr = switch(dir) {
            case NORTH -> "N"; case SOUTH -> "S"; case EAST -> "E"; case WEST -> "W"; default -> "?";
        };
        int fps = mc.getCurrentFps();

        record Seg(String t, int c) {}
        List<Seg> segs = new ArrayList<>();
        segs.add(new Seg("✦ Mila", accent(0f)));
        segs.add(new Seg("  │  ", rgba(50,50,72,255)));
        segs.add(new Seg("X ", rgba(140,140,162,255)));
        segs.add(new Seg(String.format("%.1f", px), rgba(100,220,100,255)));
        segs.add(new Seg("  Y ", rgba(140,140,162,255)));
        segs.add(new Seg(String.format("%.1f", py), rgba(240,210,80,255)));
        segs.add(new Seg("  Z ", rgba(140,140,162,255)));
        segs.add(new Seg(String.format("%.1f", pz), rgba(220,100,100,255)));
        segs.add(new Seg("  │  ", rgba(50,50,72,255)));
        segs.add(new Seg("⬆ " + dirStr, accent(0.5f)));
        segs.add(new Seg("  │  ", rgba(50,50,72,255)));
        segs.add(new Seg("FPS ", rgba(140,140,162,255)));
        int fpsCol = fps > 100 ? rgba(80,220,80,255) : fps > 50 ? rgba(240,200,60,255) : rgba(220,80,80,255);
        segs.add(new Seg(String.valueOf(fps), fpsCol));

        int totalTW = 0;
        for (Seg s : segs) totalTW += mc.textRenderer.getWidth(s.t());
        int pH = 18, padH = 14;
        int totalW = totalTW + padH;

        int ac = accent(0f);
        ctx.fill(x, y, x+totalW, y+pH, rgba(8,8,18,215));
        fillGH(ctx, x, y, x+totalW, y+2, ac, accent(1f));
        ctx.fill(x, y+2, x+2, y+pH, ac);
        fillGH(ctx, x, y+pH, x+totalW, y+pH+1, rgba(ac>>16&0xFF,ac>>8&0xFF,ac&0xFF,50), rgba(0,0,0,0));
        if (style == HudStyle.GLOW)   glow(ctx, x, y, totalW, pH, ac, 13);
        if (style == HudStyle.SHADOW) ctx.fill(x+2, y+pH, x+totalW+2, y+pH+2, rgba(0,0,0,70));
        if (edit) editBorder(ctx, x, y, totalW, pH, ac);

        int tx = x + 7, ty = y + (pH-8)/2;
        for (Seg s : segs) {
            ctx.drawText(mc.textRenderer, s.t(), tx, ty, s.c(), true);
            tx += mc.textRenderer.getWidth(s.t());
        }

        wCoords.renderedW = totalW;
        wCoords.renderedH = pH;
    }

    // ════════════════════════════════════════════════════════════════════════
    //  2. MODULE LIST
    // ════════════════════════════════════════════════════════════════════════
    private void drawModules(DrawContext ctx, MinecraftClient mc, HudStyle style, boolean edit) {
        // Не рисуем если позиция ещё не инициализирована
        if (wModules.x < 0) { wModules.renderedW=0; wModules.renderedH=0; return; }

        List<Module> active = Client.modules.stream()
                .filter(m -> m.isToggled() && !(m instanceof HUD))
                .sorted(Comparator.comparingInt(m -> -mc.textRenderer.getWidth(m.getName())))
                .collect(Collectors.toList());

        if (active.isEmpty() && !edit) {
            wModules.renderedW = 0; wModules.renderedH = 0; return;
        }

        final int EH = 13, BW = 2, PAD = 5, GAP = 1;
        int maxW = 60;
        for (Module m : active) maxW = Math.max(maxW, mc.textRenderer.getWidth(m.getName()));
        int entryW = BW + PAD + maxW + PAD;
        int totalH = Math.max(1, active.size()) * (EH + GAP) - GAP;

        int x = wModules.x, y = wModules.y;

        for (int i = 0; i < active.size(); i++) {
            Module mod  = active.get(i);
            float  t    = (float)i / Math.max(1, active.size()-1);
            int    ac   = accent(t);
            int aR=ac>>16&0xFF, aG=ac>>8&0xFF, aB=ac&0xFF;
            int    ey   = y + i*(EH+GAP);

            ctx.fill(x, ey, x+entryW, ey+EH, rgba(8,8,18,192));
            ctx.fill(x+entryW-BW, ey, x+entryW, ey+EH, ac);
            if (style == HudStyle.GLOW) {
                for (int g=1;g<=4;g++) { int ga=52-g*12; if(ga>0) ctx.fill(x+entryW-BW-g,ey,x+entryW-BW,ey+EH,rgba(aR,aG,aB,ga)); }
            }
            if (style == HudStyle.SHADOW) ctx.fill(x+2, ey+EH, x+entryW+2, ey+EH+1, rgba(0,0,0,55));
            fillGH(ctx, x, ey, x+entryW, ey+1, rgba(aR,aG,aB,i==0?120:30), rgba(aR,aG,aB,0));
            ctx.drawText(mc.textRenderer, mod.getName(), x+BW+PAD, ey+(EH-8)/2, rgba(220,220,235,255), true);
        }

        if (edit) editBorder(ctx, x, y, entryW, totalH, accent(0f));

        wModules.renderedW = entryW;
        wModules.renderedH = totalH;
    }

    // ════════════════════════════════════════════════════════════════════════
    //  3. STAFF / PLAYERS
    // ════════════════════════════════════════════════════════════════════════
    private void drawStaff(DrawContext ctx, MinecraftClient mc, HudStyle style, boolean edit) {
        int x = wStaff.x, y = wStaff.y;

        record Entry(String name, int ping, boolean staff, GameMode mode) {}
        List<Entry> entries = new ArrayList<>();

        if (mc.getNetworkHandler() != null) {
            for (var ple : mc.getNetworkHandler().getPlayerList()) {
                if (ple == null) continue;
                GameMode gm = ple.getGameMode();
                boolean isStaff = gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
                entries.add(new Entry(ple.getProfile().getName(), ple.getLatency(), isStaff, gm));
            }
            entries.sort(Comparator.<Entry,Boolean>comparing(e -> !e.staff())
                    .thenComparing(e -> e.name().toLowerCase()));
        }

        if (entries.isEmpty() && !edit) {
            wStaff.renderedW = 0; wStaff.renderedH = 0; return;
        }

        final int EH=12, TH=15, PAD=4;
        int maxNW = mc.textRenderer.getWidth("MMMMMMMMMMMMMM");
        for (Entry e : entries) {
            String dn = e.name().length()>14 ? e.name().substring(0,13)+"." : e.name();
            maxNW = Math.max(maxNW, mc.textRenderer.getWidth(dn));
        }
        int pingW = mc.textRenderer.getWidth("999ms");
        int boxW = PAD + 12 + maxNW + 8 + pingW + PAD + 2;
        int boxH = TH + Math.max(1, entries.size())*EH + 2;

        int ac = accent(0f);
        ctx.fill(x, y, x+boxW, y+TH, rgba(12,12,22,230));
        fillGH(ctx, x, y, x+boxW, y+2, ac, accent(1f));
        ctx.fill(x, y+2, x+2, y+TH, ac);
        ctx.drawText(mc.textRenderer, "⬛ Players", x+6, y+4, ac, true);
        String cntStr = String.valueOf(entries.size());
        ctx.drawText(mc.textRenderer, cntStr, x+boxW-mc.textRenderer.getWidth(cntStr)-4, y+4, rgba(120,120,145,255), true);

        if (style == HudStyle.GLOW)   glow(ctx, x, y, boxW, boxH, ac, 10);
        if (style == HudStyle.SHADOW) ctx.fill(x+2, y+boxH, x+boxW+2, y+boxH+2, rgba(0,0,0,65));
        if (edit) editBorder(ctx, x, y, boxW, boxH, ac);

        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            int ey = y+TH+i*EH;
            ctx.fill(x, ey, x+boxW, ey+EH, e.staff() ? rgba(20,14,34,210) : rgba(9,9,17,190));
            int roleCol = e.staff()
                    ? (e.mode()==GameMode.CREATIVE ? rgba(190,90,255,255) : rgba(90,170,255,255))
                    : rgba(55,55,80,255);
            ctx.fill(x, ey, x+2, ey+EH, roleCol);
            String badge = e.staff() ? (e.mode()==GameMode.CREATIVE ? "★" : "◎") : "•";
            ctx.drawText(mc.textRenderer, badge, x+PAD, ey+(EH-8)/2, roleCol, true);
            String dn = e.name().length()>14 ? e.name().substring(0,13)+"." : e.name();
            int nameCol = e.staff() ? rgba(205,155,255,255) : rgba(200,200,218,255);
            ctx.drawText(mc.textRenderer, dn, x+14, ey+(EH-8)/2, nameCol, true);
            String pingStr = e.ping()+"ms";
            int pingCol = e.ping()<80?rgba(80,220,80,255):e.ping()<150?rgba(240,200,60,255):rgba(220,80,80,255);
            ctx.drawText(mc.textRenderer, pingStr, x+boxW-mc.textRenderer.getWidth(pingStr)-3, ey+(EH-8)/2, pingCol, true);
            if (i<entries.size()-1) ctx.fill(x+2,ey+EH-1,x+boxW-2,ey+EH,rgba(28,28,48,210));
        }

        wStaff.renderedW = boxW;
        wStaff.renderedH = boxH;
    }

    // ════════════════════════════════════════════════════════════════════════
    //  4. POTIONS — ВЕРТИКАЛЬНАЯ КОЛОНКА КАРТОЧЕК
    //
    //  Каждый эффект = карточка высотой 38px:
    //  ┌─────────────────────────────┐
    //  │ ███  Speed              0:45│
    //  │ SPD  II                     │
    //  └─────────────────────────────┘
    //
    //  С каждым новым эффектом колонка растёт ВНИЗ.
    //  Нет score/очков — только название + таймер.
    // ════════════════════════════════════════════════════════════════════════
    private void drawPotions(DrawContext ctx, MinecraftClient mc, HudStyle style, boolean edit) {
        if (mc.player == null) { wPotions.renderedW=0; wPotions.renderedH=0; return; }
        if (wPotions.x < 0) { wPotions.renderedW=0; wPotions.renderedH=0; return; }

        List<StatusEffectInstance> list = new ArrayList<>(mc.player.getStatusEffects());
        list.sort(Comparator.comparingInt(e -> -e.getDuration()));

        if (list.isEmpty() && !edit) {
            wPotions.renderedW=0; wPotions.renderedH=0; return;
        }

        // Компактная строка: [цветная полоска 3px] [Название + уровень] [таймер]
        final int EH  = 14;  // высота одной строки
        final int GAP = 1;   // зазор
        final int PAD = 6;   // горизонтальный отступ

        // Ширина по самому длинному названию
        int maxNW = mc.textRenderer.getWidth("Regeneration II");
        for (StatusEffectInstance inst : list) {
            String name = buildEffName(inst.getEffectType().value(), inst.getAmplifier());
            maxNW = Math.max(maxNW, mc.textRenderer.getWidth(name));
        }
        int timerW = mc.textRenderer.getWidth("00:00");
        int totalW = 3 + PAD + maxNW + 8 + timerW + PAD;
        int count  = list.isEmpty() ? 1 : list.size();
        int totalH = count * EH + (count - 1) * GAP;

        int x = wPotions.x, y = wPotions.y;

        // Placeholder в edit-режиме
        if (list.isEmpty() && edit) {
            ctx.fill(x, y, x+totalW, y+EH, rgba(8,8,20,220));
            int ac0 = accent(0f);
            ctx.fill(x, y, x+3, y+EH, ac0);
            ctx.drawText(mc.textRenderer, "Potions", x+3+PAD, y+(EH-8)/2, rgba(100,100,130,255), true);
            editBorder(ctx, x, y, totalW, EH, ac0);
            wPotions.renderedW = totalW;
            wPotions.renderedH = EH;
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            StatusEffectInstance inst = list.get(i);
            StatusEffect eff = inst.getEffectType().value();
            int ey = y + i * (EH + GAP);

            int effCol = eff.getColor() | 0xFF000000;
            int r = effCol>>16&0xFF, g = effCol>>8&0xFF, b = effCol&0xFF;

            // Фон строки
            ctx.fill(x, ey, x+totalW, ey+EH, rgba(8,8,20,210));
            // Левая полоска цвета эффекта
            ctx.fill(x, ey, x+3, ey+EH, rgba(r,g,b,255));
            // Разделитель снизу
            if (i < list.size()-1) ctx.fill(x+3, ey+EH-1, x+totalW, ey+EH, rgba(25,25,40,180));

            // Название + уровень (цвет эффекта)
            String name = buildEffName(eff, inst.getAmplifier());
            ctx.drawText(mc.textRenderer, name, x+3+PAD, ey+(EH-8)/2, rgba(r,g,b,255), true);

            // Таймер (справа, серый / мигающий красный)
            boolean inf = inst.getDuration() == StatusEffectInstance.INFINITE;
            String timer = inf ? "∞" : effTime(inst);
            int timerCol;
            if (inst.getDuration() < 200 && !inf) {
                timerCol = (System.currentTimeMillis() / 500) % 2 == 0
                        ? rgba(240,60,60,255) : rgba(255,140,140,255);
            } else {
                timerCol = rgba(140,140,170,255);
            }
            ctx.drawText(mc.textRenderer, timer,
                    x+totalW-PAD-mc.textRenderer.getWidth(timer),
                    ey+(EH-8)/2, timerCol, true);

            if (style == HudStyle.GLOW) {
                for (int gl=1;gl<=2;gl++) {
                    ctx.fill(x-gl,ey-gl,x+totalW+gl,ey+EH+gl,rgba(r,g,b,(int)(8.0*(3-gl)/2)));
                }
            }
            if (style == HudStyle.SHADOW) ctx.fill(x+2, ey+EH, x+totalW+2, ey+EH+1, rgba(0,0,0,55));
        }

        if (edit) editBorder(ctx, x, y, totalW, totalH, accent(0f));

        wPotions.renderedW = totalW;
        wPotions.renderedH = totalH;
    }

    /** "Speed II", "Regeneration", "Strength III" и т.д. */
    private String buildEffName(StatusEffect eff, int amplifier) {
        String name = eff.getName().getString();
        if (!name.isEmpty()) name = name.substring(0,1).toUpperCase() + name.substring(1);
        if (amplifier > 0) name += " " + toRoman(amplifier + 1);
        return name;
    }

    // ════════════════════════════════════════════════════════════════════════
    //  HUD EDITOR SCREEN
    // ════════════════════════════════════════════════════════════════════════
    public class HudEditorScreen extends Screen {
        private final HUD hud;
        private Widget dragging = null;
        private int dragOX = 0, dragOY = 0;
        private boolean menuOpen = false;
        private int menuX = 0, menuY = 0;

        HudEditorScreen(HUD hud) {
            super(Text.literal("HUD Editor"));
            this.hud = hud;
        }

        @Override protected void init() {}
        @Override public boolean shouldPause() { return false; }

        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            int SW = client.getWindow().getScaledWidth();
            int SH = client.getWindow().getScaledHeight();

            ctx.fill(0, 0, SW, SH, rgba(0,0,0,115));

            if (dragging != null) {
                dragging.x = clamp(mx - dragOX, 0, SW - Math.max(1, dragging.renderedW));
                dragging.y = clamp(my - dragOY, 0, SH - Math.max(1, dragging.renderedH));
            }

            hud.drawAll(ctx, client, SW, SH, hud.styleSetting.getValue(), true);

            if (dragging == null) {
                Widget hov = hitTest(mx, my);
                if (hov != null)
                    ctx.fill(hov.x-1, hov.y-1, hov.x+hov.renderedW+1, hov.y+hov.renderedH+1, rgba(255,255,255,18));
            } else {
                ctx.fill(dragging.x-1, dragging.y-1, dragging.x+dragging.renderedW+1, dragging.y+dragging.renderedH+1, rgba(255,255,255,30));
            }

            // Заголовок редактора
            String title = "  ✦ HUD EDITOR  ";
            int tW = client.textRenderer.getWidth(title)+4;
            int tx = SW/2-tW/2;
            ctx.fill(tx, 3, tx+tW, 17, rgba(8,8,18,235));
            fillGH(ctx, tx, 3, tx+tW, 5, hud.accent(0f), hud.accent(1f));
            ctx.drawText(client.textRenderer, title, tx+2, 6, hud.accent(0f), true);

            String hint = "LMB — перетащить  │  RMB — меню виджетов  │  Esc — выйти";
            ctx.drawText(client.textRenderer, hint,
                    SW/2 - client.textRenderer.getWidth(hint)/2, SH-12,
                    rgba(140,140,165,200), true);

            if (dragging != null) {
                String nm = dragging.label + ": " + dragging.x + ", " + dragging.y;
                ctx.drawText(client.textRenderer, nm, dragging.x, dragging.y - 11, hud.accent(0f), true);
            }

            if (menuOpen) renderContextMenu(ctx, SW, SH);

            super.render(ctx, mx, my, delta);
        }

        private void renderContextMenu(DrawContext ctx, int SW, int SH) {
            final int MW=155, ITEM=16, HDR=14;
            int mh = HDR + hud.ALL.size()*ITEM + 3;
            int cx = clamp(menuX, 2, SW-MW-2);
            int cy = clamp(menuY, 2, SH-mh-2);
            int ac = hud.accent(0f);

            ctx.fill(cx, cy, cx+MW, cy+mh, rgba(11,11,21,248));
            fillGH(ctx, cx, cy, cx+MW, cy+2, ac, hud.accent(1f));
            ctx.fill(cx, cy, cx+1, cy+mh, ac);
            ctx.fill(cx+MW-1, cy, cx+MW, cy+mh, rgba(35,35,55,230));
            ctx.fill(cx, cy+mh-1, cx+MW, cy+mh, rgba(35,35,55,230));
            ctx.fill(cx+1, cy+2, cx+MW-1, cy+HDR, rgba(ac>>16&0xFF, ac>>8&0xFF, ac&0xFF, 28));
            ctx.drawText(client.textRenderer, "Виджеты", cx+6, cy+3, ac, true);

            for (int i = 0; i < hud.ALL.size(); i++) {
                Widget w = hud.ALL.get(i);
                int iy = cy+HDR+i*ITEM;
                boolean hov = isMenuItemHovered(cx, iy, MW, ITEM);
                if (hov) ctx.fill(cx+1, iy, cx+MW-1, iy+ITEM, rgba(255,255,255,12));
                if (i < hud.ALL.size()-1) ctx.fill(cx+2, iy+ITEM-1, cx+MW-2, iy+ITEM, rgba(28,28,46,220));
                int cbx=cx+5, cby=iy+(ITEM-9)/2;
                ctx.fill(cbx, cby, cbx+9, cby+9, rgba(18,18,30,255));
                ctx.fill(cbx, cby, cbx+9, cby+1, rgba(60,60,88,255));
                ctx.fill(cbx, cby, cbx+1, cby+9, rgba(60,60,88,255));
                if (w.visible) ctx.fill(cbx+2, cby+2, cbx+7, cby+7, ac);
                ctx.drawText(client.textRenderer, w.label, cbx+12, iy+(ITEM-8)/2,
                        w.visible ? rgba(218,218,235,255) : rgba(88,88,110,255), true);
            }
        }

        private boolean isMenuItemHovered(int cx, int iy, int mw, int ih) {
            double sf = client.getWindow().getScaleFactor();
            double rmx = client.mouse.getX()/sf, rmy = client.mouse.getY()/sf;
            return rmx>=cx && rmx<=cx+mw && rmy>=iy && rmy<iy+ih;
        }

        private Widget hitTest(int mx, int my) {
            for (int i = hud.ALL.size()-1; i >= 0; i--) {
                Widget w = hud.ALL.get(i);
                if (w.visible && w.contains(mx, my)) return w;
            }
            return null;
        }

        @Override
        public boolean mouseClicked(double mx, double my, int btn) {
            int SW = client.getWindow().getScaledWidth();
            int SH = client.getWindow().getScaledHeight();
            int imx=(int)mx, imy=(int)my;

            if (btn == 0) {
                if (menuOpen) {
                    final int MW=155, ITEM=16, HDR=14;
                    int mh = HDR + hud.ALL.size()*ITEM + 3;
                    int cx = clamp(menuX, 2, SW-MW-2);
                    int cy = clamp(menuY, 2, SH-mh-2);
                    if (imx>=cx && imx<=cx+MW && imy>=cy && imy<=cy+mh) {
                        for (int i=0; i<hud.ALL.size(); i++) {
                            int iy = cy+HDR+i*ITEM;
                            if (imy>=iy && imy<iy+ITEM) { hud.ALL.get(i).visible = !hud.ALL.get(i).visible; return true; }
                        }
                    }
                    menuOpen = false; return true;
                }
                Widget hit = hitTest(imx, imy);
                if (hit != null) { dragging = hit; dragOX = imx - hit.x; dragOY = imy - hit.y; return true; }
            }
            if (btn == 1) { menuOpen = true; menuX = imx; menuY = imy; return true; }
            return super.mouseClicked(mx, my, btn);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
            return dragging != null || super.mouseDragged(mx, my, btn, dx, dy);
        }

        @Override
        public boolean mouseReleased(double mx, double my, int btn) {
            if (btn == 0 && dragging != null) { dragging = null; return true; }
            return super.mouseReleased(mx, my, btn);
        }

        @Override
        public boolean keyPressed(int key, int scan, int mods) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { client.setScreen(null); return true; }
            return super.keyPressed(key, scan, mods);
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  ЦВЕТ — полная синхронизация с ClickGUI Theme
    // ════════════════════════════════════════════════════════════════════════

    /**
     * Возвращает accent-цвет активной темы ClickGUI.
     * t=0.0 → primary, t=0.5 → secondary, t=1.0 → tertiary (для 3-цветных тем)
     */
    int accent(float t) {
        ClickGUI.ClickGUIScreen.Theme theme = ClickGUI.ClickGUIScreen.activeTheme();
        float ph = (System.currentTimeMillis() % ClickGUI.ClickGUIScreen.RAINBOW_PHASE_MS)
                / (float) ClickGUI.ClickGUIScreen.RAINBOW_PHASE_MS;
        if (t < 0.34f) return theme.accent(ph);
        if (t < 0.67f) return theme.accent2(ph);
        return theme.accent3(ph);
    }

    /** Только primary accent (удобный алиас) */
    int accent1() { return accent(0f); }

    /** Только secondary accent */
    int accent2() { return accent(0.5f); }

    /** Только tertiary accent */
    int accent3() { return accent(1.0f); }

    /** Статический метод для совместимости (вызывается из HudEditorScreen и ClickGUI) */
    static int rainbowColor(float t) {
        return ClickGUI.ClickGUIScreen.rainbowColor(t);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  УТИЛИТЫ
    // ════════════════════════════════════════════════════════════════════════
    static void fillGH(DrawContext ctx, int x1, int y1, int x2, int y2, int c1, int c2) {
        int steps = Math.max(1, x2-x1);
        for (int i=0; i<steps; i++)
            ctx.fill(x1+i, y1, x1+i+1, y2, lerpC(c1, c2, (float)i/steps));
    }

    static void glow(DrawContext ctx, int x, int y, int w, int h, int col, int maxA) {
        int r=col>>16&0xFF, g=col>>8&0xFF, b=col&0xFF, L=5;
        for (int i=L; i>=1; i--)
            ctx.fill(x-i, y-i, x+w+i, y+h+i, rgba(r,g,b,(int)(maxA*i/(float)(L+1))));
    }

    static void editBorder(DrawContext ctx, int x, int y, int w, int h, int col) {
        ctx.fill(x,y,x+w,y+1,col); ctx.fill(x,y+h-1,x+w,y+h,col);
        ctx.fill(x,y,x+1,y+h,col); ctx.fill(x+w-1,y,x+w,y+h,col);
        int C = rgba(255,255,255,200);
        ctx.fill(x-1,y-1,x+6,y,C);   ctx.fill(x,y-1,x+1,y+6,C);
        ctx.fill(x+w-6,y-1,x+w+1,y,C); ctx.fill(x+w,y-1,x+w+1,y+6,C);
        ctx.fill(x-1,y+h,x+6,y+h+1,C); ctx.fill(x,y+h-5,x+1,y+h+1,C);
        ctx.fill(x+w-6,y+h,x+w+1,y+h+1,C); ctx.fill(x+w,y+h-5,x+w+1,y+h+1,C);
    }

    static int lerpC(int c1, int c2, float t) {
        return rgba(lerp(c1>>16&0xFF,c2>>16&0xFF,t), lerp(c1>>8&0xFF,c2>>8&0xFF,t),
                lerp(c1&0xFF,c2&0xFF,t),          lerp(c1>>24&0xFF,c2>>24&0xFF,t));
    }
    static int lerp(int a, int b, float t) { return (int)(a+(b-a)*t); }
    static int clamp(int v, int mn, int mx) { return Math.max(mn, Math.min(mx, v)); }
    static int rgba(int r, int g, int b, int a) { return (a<<24)|(r<<16)|(g<<8)|b; }

    private String effAbbr(StatusEffect eff) {
        String name = eff.getName().getString();
        if (name.length() <= 3) return name.toUpperCase();
        String[] words = name.split("[ _]");
        if (words.length >= 2) {
            StringBuilder sb = new StringBuilder();
            for (String w : words) if (!w.isEmpty()) sb.append(Character.toUpperCase(w.charAt(0)));
            String abbr = sb.toString();
            return abbr.length() >= 3 ? abbr.substring(0,3) : abbr;
        }
        return name.substring(0,3).toUpperCase();
    }

    private String effTime(StatusEffectInstance inst) {
        int t = inst.getDuration();
        if (t == StatusEffectInstance.INFINITE) return "∞";
        int s=t/20, m=s/60; s=s%60;
        return m>0 ? m+":"+String.format("%02d",s) : "0:"+String.format("%02d",s);
    }

    private String toRoman(int n) {
        return switch(n){case 2->"II";case 3->"III";case 4->"IV";case 5->"V";case 6->"VI";default->String.valueOf(n);};
    }
}