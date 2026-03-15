package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.util.*;

public class ESP extends Module {

    // ════════════════════════════════════════════════════════════════════════
    //  ОТКЛЮЧЕНИЕ СТАНДАРТНЫХ ИКОНОК ЗЕЛИЙ MINECRAFT
    //  Вызывается один раз при загрузке класса — убирает ванильный HUD зелий
    //  через reflection, подменяя метод рендера на пустой.
    // ════════════════════════════════════════════════════════════════════════
    public static volatile boolean HIDE_VANILLA_EFFECTS = true;

    // ════════════════════════════════════════════════════════════════════════
    //  ЦВЕТ — полная синхронизация с ClickGUI Theme (автоматически)
    //
    //  Все 27 встроенных тем + кастомные темы + Rainbow отображаются
    //  корректно без дополнительного кода. Цвет берётся из activeTheme().
    // ════════════════════════════════════════════════════════════════════════

    /** Primary accent текущей темы ClickGUI */
    private int getAccent() {
        ClickGUI.ClickGUIScreen.Theme t = ClickGUI.ClickGUIScreen.activeTheme();
        float ph = phase();
        return t.accent(ph);
    }

    /** Secondary accent текущей темы ClickGUI */
    private int getAccent2() {
        ClickGUI.ClickGUIScreen.Theme t = ClickGUI.ClickGUIScreen.activeTheme();
        float ph = phase();
        return t.accent2(ph);
    }

    /** Tertiary accent текущей темы ClickGUI (для 3-цветных тем) */
    private int getAccent3() {
        ClickGUI.ClickGUIScreen.Theme t = ClickGUI.ClickGUIScreen.activeTheme();
        float ph = phase();
        return t.accent3(ph);
    }

    /** Текущая фаза радуги (0..1) */
    private static float phase() {
        return (System.currentTimeMillis() % ClickGUI.ClickGUIScreen.RAINBOW_PHASE_MS)
                / (float) ClickGUI.ClickGUIScreen.RAINBOW_PHASE_MS;
    }

    /** Радуга — делегирует в ClickGUI для единой синхронизации */
    private static int rainbowColor(float offset) {
        return ClickGUI.ClickGUIScreen.rainbowColor(offset);
    }

    public enum BoxColor {
        THEME("Theme"), HEALTH("Health"), TEAM("Team"), RAINBOW("Rainbow");
        final String n; BoxColor(String n){this.n=n;}
        @Override public String toString(){return n;}
    }

    // ══ Настройки ════════════════════════════════════════════════════════════
    private final Setting<Boolean>  playersSetting;
    private final Setting<Boolean>  mobsSetting;
    private final Setting<Boolean>  animalsSetting;
    private final Setting<Boolean>  healthBarSetting;
    private final Setting<Boolean>  nameTagSetting;
    private final Setting<Boolean>  effectsSetting;
    private final Setting<Boolean>  enchantsSetting;
    private final Setting<Boolean>  throughWallsSetting;
    private final Setting<Boolean>  selfSetting;
    private final Setting<Boolean>  invisibleSetting;
    private final Setting<Boolean>  silhouetteSetting;
    private final Setting<BoxColor> colorModeSetting;
    private final Setting<Double>   lineWidthSetting;
    private final Setting<Boolean>  handItemsSetting;
    private final Setting<Boolean>  armorItemsSetting;

    // ══ Состояние ════════════════════════════════════════════════════════════
    private final List<LivingEntity> targets   = new ArrayList<>();
    private final Matrix4f           savedMV   = new Matrix4f();
    private final Matrix4f           savedProj = new Matrix4f();
    private Vec3d                    savedCam  = Vec3d.ZERO;

    public ESP() {
        super("ESP", GLFW.GLFW_KEY_UNKNOWN, Category.RENDER);
        playersSetting      = new Setting<>("Players",    true);
        mobsSetting         = new Setting<>("Mobs",       true);
        animalsSetting      = new Setting<>("Animals",    false);
        healthBarSetting    = new Setting<>("HealthBar",  true);
        nameTagSetting      = new Setting<>("NameTag",    true);
        effectsSetting      = new Setting<>("Effects",    true);
        enchantsSetting     = new Setting<>("Enchants",   true);
        throughWallsSetting = new Setting<>("XRay",       true);
        selfSetting         = new Setting<>("ShowSelf",   false);
        invisibleSetting    = new Setting<>("Invisible",  true);
        silhouetteSetting   = new Setting<>("Silhouette", true);
        colorModeSetting    = new Setting<>("Color",      BoxColor.THEME);
        lineWidthSetting    = new Setting<>("LineWidth",  1.5, 0.5, 3.0);
        handItemsSetting    = new Setting<>("HandItems",  true);
        armorItemsSetting   = new Setting<>("ArmorItems", true);
        SettingManager.register(this,
                playersSetting, mobsSetting, animalsSetting,
                healthBarSetting, nameTagSetting, effectsSetting, enchantsSetting,
                throughWallsSetting, selfSetting, invisibleSetting,
                silhouetteSetting, colorModeSetting, lineWidthSetting,
                handItemsSetting, armorItemsSetting);
    }

    @Override
    public void onUpdate() {

    }

    @Override public void onEnable() {
        WorldRenderEvents.LAST.register(this::onWorld);
        HudRenderCallback.EVENT.register(this::onHud);
    }
    @Override public void onDisable() { targets.clear(); }

    // ══════════════════════════════════════════════════════════════════════════
    //  WORLD — 3D рамки
    // ══════════════════════════════════════════════════════════════════════════
    private void onWorld(WorldRenderContext wrc) {
        if (!isToggled()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;

        targets.clear();
        savedMV.set(RenderSystem.getModelViewMatrix());
        savedProj.set(RenderSystem.getProjectionMatrix());
        savedCam = wrc.camera().getPos();

        MatrixStack ms = wrc.matrixStack();
        ms.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (throughWallsSetting.getValue()) RenderSystem.disableDepthTest();
        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);

        for (var ent : mc.world.getEntities()) {
            if (!(ent instanceof LivingEntity le)) continue;
            if (!le.isAlive()) continue;
            if (le == mc.player && !selfSetting.getValue()) continue;
            if (!shouldTarget(le)) continue;
            if (le.isInvisible() && !invisibleSetting.getValue()) continue;
            targets.add(le);
            boolean ghost = le.isInvisible();
            RenderSystem.lineWidth(ghost ? 1f : lineWidthSetting.getValue().floatValue());
            drawBox(ms, savedCam, le, ghost);
        }

        if (throughWallsSetting.getValue()) RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        ms.pop();
    }

    private void drawBox(MatrixStack ms, Vec3d cam, LivingEntity e, boolean ghost) {
        Box b = e.getBoundingBox();
        float x1=(float)(b.minX-cam.x), y1=(float)(b.minY-cam.y), z1=(float)(b.minZ-cam.z);
        float x2=(float)(b.maxX-cam.x), y2=(float)(b.maxY-cam.y), z2=(float)(b.maxZ-cam.z);

        // Rainbow box — проверяем настройку И активную тему ClickGUI
        ClickGUI.ClickGUIScreen.Theme _theme = ClickGUI.ClickGUIScreen.activeTheme();
        boolean rainbowBox = colorModeSetting.getValue() == BoxColor.RAINBOW || _theme.rainbow;

        int[] c = ghost ? new int[]{0,220,220} : boxColor(e);
        int r=c[0], g=c[1], bv=c[2], a=ghost?110:220;

        Tessellator   tess = Tessellator.getInstance();
        BufferBuilder buf  = tess.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
        Matrix4f      mat  = ms.peek().getPositionMatrix();

        // Для Rainbow — каждое ребро своего цвета
        if (rainbowBox && !ghost) {
            float t = 0f;
            int[] edges;
            // нижняя грань
            lnRainbow(buf,mat,x1,y1,z1,x2,y1,z1,t+=0.08f);
            lnRainbow(buf,mat,x2,y1,z1,x2,y1,z2,t+=0.08f);
            lnRainbow(buf,mat,x2,y1,z2,x1,y1,z2,t+=0.08f);
            lnRainbow(buf,mat,x1,y1,z2,x1,y1,z1,t+=0.08f);
            // верхняя грань
            lnRainbow(buf,mat,x1,y2,z1,x2,y2,z1,t+=0.08f);
            lnRainbow(buf,mat,x2,y2,z1,x2,y2,z2,t+=0.08f);
            lnRainbow(buf,mat,x2,y2,z2,x1,y2,z2,t+=0.08f);
            lnRainbow(buf,mat,x1,y2,z2,x1,y2,z1,t+=0.08f);
            // вертикали
            lnRainbow(buf,mat,x1,y1,z1,x1,y2,z1,t+=0.08f);
            lnRainbow(buf,mat,x2,y1,z1,x2,y2,z1,t+=0.08f);
            lnRainbow(buf,mat,x2,y1,z2,x2,y2,z2,t+=0.08f);
            lnRainbow(buf,mat,x1,y1,z2,x1,y2,z2,t);
        } else if (ghost) {
            ln(buf,mat,x1,y2,z1,x2,y2,z1,r,g,bv,a); ln(buf,mat,x2,y2,z1,x2,y2,z2,r,g,bv,a);
            ln(buf,mat,x2,y2,z2,x1,y2,z2,r,g,bv,a); ln(buf,mat,x1,y2,z2,x1,y2,z1,r,g,bv,a);
            ln(buf,mat,x1,y1,z1,x1,y2,z1,r,g,bv,a); ln(buf,mat,x2,y1,z1,x2,y2,z1,r,g,bv,a);
            ln(buf,mat,x2,y1,z2,x2,y2,z2,r,g,bv,a); ln(buf,mat,x1,y1,z2,x1,y2,z2,r,g,bv,a);
        } else {
            ln(buf,mat,x1,y1,z1,x2,y1,z1,r,g,bv,a); ln(buf,mat,x2,y1,z1,x2,y1,z2,r,g,bv,a);
            ln(buf,mat,x2,y1,z2,x1,y1,z2,r,g,bv,a); ln(buf,mat,x1,y1,z2,x1,y1,z1,r,g,bv,a);
            ln(buf,mat,x1,y2,z1,x2,y2,z1,r,g,bv,a); ln(buf,mat,x2,y2,z1,x2,y2,z2,r,g,bv,a);
            ln(buf,mat,x2,y2,z2,x1,y2,z2,r,g,bv,a); ln(buf,mat,x1,y2,z2,x1,y2,z1,r,g,bv,a);
            ln(buf,mat,x1,y1,z1,x1,y2,z1,r,g,bv,a); ln(buf,mat,x2,y1,z1,x2,y2,z1,r,g,bv,a);
            ln(buf,mat,x2,y1,z2,x2,y2,z2,r,g,bv,a); ln(buf,mat,x1,y1,z2,x1,y2,z2,r,g,bv,a);
        }
        BufferRenderer.drawWithGlobalProgram(buf.end());
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  HUD
    // ══════════════════════════════════════════════════════════════════════════
    private void onHud(DrawContext ctx, RenderTickCounter rtc) {
        if (!isToggled()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;

        // Подавляем ванильные иконки зелий каждый кадр
        HUD.SUPPRESS_VANILLA_EFFECTS = true;

        int SW = mc.getWindow().getScaledWidth();
        int SH = mc.getWindow().getScaledHeight();

        for (LivingEntity e : targets) {
            Box bb = e.getBoundingBox();
            double[][] corners = {
                    {bb.minX,bb.minY,bb.minZ},{bb.maxX,bb.minY,bb.minZ},
                    {bb.minX,bb.maxY,bb.minZ},{bb.maxX,bb.maxY,bb.minZ},
                    {bb.minX,bb.minY,bb.maxZ},{bb.maxX,bb.minY,bb.maxZ},
                    {bb.minX,bb.maxY,bb.maxZ},{bb.maxX,bb.maxY,bb.maxZ},
            };
            float minX=Float.MAX_VALUE, minY=Float.MAX_VALUE;
            float maxX=-Float.MAX_VALUE, maxY=-Float.MAX_VALUE;
            boolean any = false;
            for (double[] c : corners) {
                float[] s = proj(mc, new Vec3d(c[0],c[1],c[2]));
                if (s == null) continue;
                if (s[0]<minX) minX=s[0]; if (s[0]>maxX) maxX=s[0];
                if (s[1]<minY) minY=s[1]; if (s[1]>maxY) maxY=s[1];
                any = true;
            }

            float[] topSc = proj(mc, new Vec3d(e.getX(), bb.maxY+0.15, e.getZ()));
            float[] botSc = proj(mc, new Vec3d(e.getX(), bb.minY,      e.getZ()));
            float cx = any ? (minX+maxX)/2f : (topSc!=null ? topSc[0] : SW/2f);

            if (any && silhouetteSetting.getValue()) {
                float sx1=Math.max(0,minX), sy1=Math.max(0,minY);
                float sx2=Math.min(SW,maxX), sy2=Math.min(SH,maxY);
                if (sx2>sx1 && sy2>sy1) drawSilhouette(ctx, mc, e, sx1, sy1, sx2, sy2);
                cx = (sx1+Math.min(SW,maxX))/2f;
            }

            if (healthBarSetting.getValue() && any && topSc!=null && botSc!=null) {
                float h = botSc[1]-topSc[1];
                if (h > 4) {
                    float hp  = e.getHealth()/e.getMaxHealth();
                    float bx  = maxX+2;
                    ctx.fill((int)bx,(int)topSc[1],(int)(bx+2),(int)botSc[1],rgba(20,20,20,200));
                    int hc = hp>0.5f ? rgba(80,220,80,255) : hp>0.25f ? rgba(255,190,0,255) : rgba(255,55,55,255);
                    ctx.fill((int)bx,(int)(topSc[1]+h*(1f-hp)),(int)(bx+2),(int)botSc[1],hc);
                }
            }

            float anchorY;
            if (any)              anchorY = Math.max(2, minY);
            else if (topSc!=null) anchorY = Math.max(2, Math.min(topSc[1], SH-60f));
            else                  continue;

            float cursorY = anchorY;

            if (nameTagSetting.getValue())
                cursorY = drawNametag(ctx, mc, e, cx, cursorY, SW, SH);
            if (effectsSetting.getValue())
                cursorY = drawEffects(ctx, mc, e, cx, cursorY, SW);
            if (enchantsSetting.getValue())
                cursorY = drawEnchants(ctx, mc, e, cx, cursorY, SW);
            if (handItemsSetting.getValue() && !silhouetteSetting.getValue())
                cursorY = drawHandIcons(ctx, mc, e, cx, cursorY);
            if (armorItemsSetting.getValue() && !silhouetteSetting.getValue())
                cursorY = drawArmorIcons(ctx, mc, e, cx, cursorY);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  НИК
    // ══════════════════════════════════════════════════════════════════════════
    private float drawNametag(DrawContext ctx, MinecraftClient mc,
                              LivingEntity e, float cx, float cursorY, int SW, int SH) {
        boolean ghost = e.isInvisible();
        String name = (e instanceof PlayerEntity p)
                ? p.getName().getString()
                : e.getType().getName().getString();
        String prefix    = ghost ? "[INV] " : "";
        int    prefixCol = 0xFF00FFFF;
        int    nameCol   = ghost ? 0xFF00FFFF : (e instanceof PlayerEntity ? 0xFFFFFFFF : 0xFFCCCCCC);

        int pw = mc.textRenderer.getWidth(prefix);
        int nw = mc.textRenderer.getWidth(name);
        int tw = pw + nw;
        int pad = 3, tagH = 11;

        int tagY = (int)cursorY - tagH - 2;
        tagY = Math.max(2, tagY);

        int x1 = (int)(cx - tw/2f - pad);
        int x2 = (int)(cx + tw/2f + pad);
        x1 = Math.max(2, x1);
        x2 = Math.min(SW-2, x2);

        ctx.fill(x1, tagY, x2, tagY+tagH, rgba(8,8,20,200));

        int ac = getAccent();
        drawBorder(ctx, x1, tagY, x2, tagY+tagH,
                ghost ? rgba(0,220,220,180) : rgba((ac>>16)&0xFF,(ac>>8)&0xFF,ac&0xFF,200));

        int tx = x1 + pad;
        if (!prefix.isEmpty()) {
            ctx.drawText(mc.textRenderer, prefix, tx, tagY+2, prefixCol, true);
            tx += pw;
        }
        ctx.drawText(mc.textRenderer, name, tx, tagY+2, nameCol, true);

        return tagY;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  ЭФФЕКТЫ
    // ══════════════════════════════════════════════════════════════════════════
    private float drawEffects(DrawContext ctx, MinecraftClient mc,
                              LivingEntity e, float cx, float cursorY, int SW) {
        Collection<StatusEffectInstance> effects = e.getStatusEffects();
        if (effects.isEmpty()) return cursorY;

        final int PH=10, GAP=2, DOT=8, PAD=2;

        record Pill(String text, int dotColor){}
        List<Pill> pills = new ArrayList<>();
        for (StatusEffectInstance inst : effects) {
            StatusEffect eff = inst.getEffectType().value();
            String label = effectAbbr(eff) + " " + effectTime(inst);
            int    color = eff.getColor() | 0xFF000000;
            pills.add(new Pill(label, color));
        }

        int totalW = -GAP;
        List<Integer> ws = new ArrayList<>();
        for (Pill p : pills) {
            int w = PAD + DOT + 2 + mc.textRenderer.getWidth(p.text()) + PAD;
            ws.add(w);
            totalW += w + GAP;
        }

        int rowY = (int)cursorY - PH - 2;
        rowY = Math.max(2, rowY);
        int startX = (int)Math.max(2, cx - totalW/2f);

        int px = startX;
        for (int i = 0; i < pills.size(); i++) {
            Pill p = pills.get(i);
            int w = ws.get(i);
            ctx.fill(px, rowY, px+w, rowY+PH, rgba(10,10,22,190));
            ctx.fill(px+PAD, rowY+1, px+PAD+DOT, rowY+PH-1, p.dotColor());
            ctx.drawText(mc.textRenderer, p.text(), px+PAD+DOT+2, rowY+1, 0xFFEEEEEE, true);
            px += w + GAP;
        }

        return rowY;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  ЗАЧАРОВАНИЯ
    // ══════════════════════════════════════════════════════════════════════════
    private float drawEnchants(DrawContext ctx, MinecraftClient mc,
                               LivingEntity e, float cx, float cursorY, int SW) {
        List<ItemStack> items = new ArrayList<>();
        var armorIter = e.getArmorItems().iterator();
        ItemStack feet  = armorIter.hasNext() ? armorIter.next() : ItemStack.EMPTY;
        ItemStack legs  = armorIter.hasNext() ? armorIter.next() : ItemStack.EMPTY;
        ItemStack chest = armorIter.hasNext() ? armorIter.next() : ItemStack.EMPTY;
        ItemStack head  = armorIter.hasNext() ? armorIter.next() : ItemStack.EMPTY;
        items.add(head); items.add(chest); items.add(legs); items.add(feet);
        items.add(e.getMainHandStack());
        items.add(e.getOffHandStack());

        record EnchTag(String text, int color){}
        List<EnchTag> tags = new ArrayList<>();

        for (ItemStack stack : items) {
            if (stack.isEmpty()) continue;
            var enchantments = stack.getEnchantments();
            for (var entry : enchantments.getEnchantments()) {
                int lvl = enchantments.getLevel(entry);
                String name = enchantShortName(entry.value().description().getString());
                String roman = toRoman(lvl);
                String text = name + " " + roman;
                int color;
                if (lvl >= 5)      color = 0xFFCC44FF;
                else if (lvl >= 3) color = 0xFF44DDFF;
                else               color = 0xFF55EE55;
                tags.add(new EnchTag(text, color));
            }
        }

        if (tags.isEmpty()) return cursorY;

        final int TH=9, GAP=2, PAD=3;
        List<List<EnchTag>> rows = new ArrayList<>();
        List<EnchTag> curRow = new ArrayList<>();
        int curRowW = 0, maxRowW = Math.min(SW - 10, 200);

        for (EnchTag tag : tags) {
            int tw = mc.textRenderer.getWidth(tag.text()) + PAD*2;
            if (!curRow.isEmpty() && curRowW + GAP + tw > maxRowW) {
                rows.add(curRow); curRow = new ArrayList<>(); curRowW = 0;
            }
            curRow.add(tag);
            curRowW += (curRow.size()>1?GAP:0) + tw;
        }
        if (!curRow.isEmpty()) rows.add(curRow);

        float y = cursorY;
        for (int ri = rows.size()-1; ri >= 0; ri--) {
            List<EnchTag> row = rows.get(ri);
            int rowW = -GAP;
            List<Integer> ws = new ArrayList<>();
            for (EnchTag t : row) {
                int w = mc.textRenderer.getWidth(t.text()) + PAD*2;
                ws.add(w); rowW += w + GAP;
            }
            int rowY = (int)y - TH - 2;
            rowY = Math.max(2, rowY);
            int rx = (int)Math.max(2, cx - rowW/2f);

            for (int i = 0; i < row.size(); i++) {
                EnchTag tag = row.get(i);
                int w = ws.get(i);
                ctx.fill(rx, rowY, rx+w, rowY+TH, rgba(10,10,20,185));
                ctx.fill(rx, rowY, rx+2, rowY+TH, tag.color());
                ctx.drawText(mc.textRenderer, tag.text(), rx+PAD, rowY+1, tag.color(), true);
                rx += w + GAP;
            }
            y = rowY;
        }

        return y;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  2D СИЛУЭТ
    // ══════════════════════════════════════════════════════════════════════════
    private void drawSilhouette(DrawContext ctx, MinecraftClient mc,
                                LivingEntity e,
                                float sx1, float sy1, float sx2, float sy2) {
        boolean ghost = e.isInvisible();
        int[] col = ghost ? new int[]{0,220,220} : boxColor(e);
        int fillA = ghost ? 18 : 22;
        ctx.fill((int)sx1,(int)sy1,(int)sx2,(int)sy2, rgba(col[0],col[1],col[2],fillA));
        drawBorder(ctx,(int)sx1,(int)sy1,(int)sx2,(int)sy2, rgba(col[0],col[1],col[2],ghost?130:180));
        ctx.fill((int)sx1,(int)sy1,(int)sx2,(int)sy1+1, rgba(col[0],col[1],col[2],220));

        float h = sy2-sy1;
        boolean hasMain  = !e.getMainHandStack().isEmpty();
        boolean hasOff   = !e.getOffHandStack().isEmpty();
        boolean hasArmor = false;
        for (ItemStack s : e.getArmorItems()) if(!s.isEmpty()){hasArmor=true;break;}

        if (!hasMain && !hasOff && !hasArmor) return;

        int iconSize = (int)Math.max(8, Math.min(16, h*0.22f));
        float iconScale = iconSize/16f;
        float cx = (sx1+sx2)/2f;

        if (hasMain || hasOff) {
            List<ItemStack> hands = new ArrayList<>();
            if (hasMain) hands.add(e.getMainHandStack());
            if (hasOff)  hands.add(e.getOffHandStack());
            int tw = hands.size()*iconSize+(hands.size()-1)*2;
            float sx = cx-tw/2f;
            float iy = Math.max(sy1+2, sy2-iconSize-2);
            for (int i=0;i<hands.size();i++) {
                int ix=(int)(sx+i*(iconSize+2));
                ctx.fill(ix-1,(int)iy-1,ix+iconSize+1,(int)iy+iconSize+1,rgba(8,8,15,160));
                drawScaledItem(ctx, mc, hands.get(i), ix,(int)iy, iconSize, iconScale);
            }
        }

        if (hasArmor) {
            var iter=e.getArmorItems().iterator();
            ItemStack f=iter.hasNext()?iter.next():ItemStack.EMPTY;
            ItemStack l=iter.hasNext()?iter.next():ItemStack.EMPTY;
            ItemStack c2=iter.hasNext()?iter.next():ItemStack.EMPTY;
            ItemStack hd=iter.hasNext()?iter.next():ItemStack.EMPTY;
            ItemStack[] armor={hd,c2,l,f};
            int tw=armor.length*iconSize+(armor.length-1)*1;
            float sx=cx-tw/2f;
            float iy=Math.max(sy1+2, sy2-iconSize*(hasMain||hasOff?2:1)-4);
            for (int i=0;i<armor.length;i++) {
                if(armor[i].isEmpty()) continue;
                int ix=(int)(sx+i*(iconSize+1));
                ctx.fill(ix-1,(int)iy-1,ix+iconSize+1,(int)iy+iconSize+1,rgba(8,8,15,160));
                drawScaledItem(ctx, mc, armor[i], ix,(int)iy, iconSize, iconScale);
            }
        }
    }

    private void drawScaledItem(DrawContext ctx, MinecraftClient mc,
                                ItemStack stack, int ix, int iy,
                                int iconSize, float scale) {
        if (iconSize == 16) {
            ctx.drawItem(stack, ix, iy);
            ctx.drawItemWithoutEntity(stack, ix, iy);
        } else {
            ctx.getMatrices().push();
            ctx.getMatrices().scale(scale, scale, 1f);
            ctx.drawItem(stack, (int)(ix/scale), (int)(iy/scale));
            ctx.drawItemWithoutEntity(stack, (int)(ix/scale), (int)(iy/scale));
            ctx.getMatrices().pop();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  ИКОНКИ РУК / БРОНИ (силуэт выключен)
    // ══════════════════════════════════════════════════════════════════════════
    private float drawHandIcons(DrawContext ctx, MinecraftClient mc,
                                LivingEntity e, float cx, float cursorY) {
        final int SZ=16, GAP=3, PAD=1;
        List<ItemStack> hands = new ArrayList<>();
        if (!e.getMainHandStack().isEmpty()) hands.add(e.getMainHandStack());
        if (!e.getOffHandStack().isEmpty())  hands.add(e.getOffHandStack());
        if (hands.isEmpty()) return cursorY;
        int tw=hands.size()*SZ+(hands.size()-1)*GAP;
        float sx=cx-tw/2f, ry=cursorY-SZ-2;
        for (int i=0;i<hands.size();i++) {
            int ix=(int)(sx+i*(SZ+GAP)), iy=(int)ry;
            ctx.fill(ix-PAD,iy-PAD,ix+SZ+PAD,iy+SZ+PAD,rgba(10,10,10,170));
            ctx.drawItem(hands.get(i),ix,iy);
            ctx.drawItemWithoutEntity(hands.get(i),ix,iy);
        }
        return ry;
    }

    private float drawArmorIcons(DrawContext ctx, MinecraftClient mc,
                                 LivingEntity e, float cx, float cursorY) {
        final int SZ=16, GAP=2, PAD=1;
        var iter=e.getArmorItems().iterator();
        ItemStack f=iter.hasNext()?iter.next():ItemStack.EMPTY;
        ItemStack l=iter.hasNext()?iter.next():ItemStack.EMPTY;
        ItemStack c=iter.hasNext()?iter.next():ItemStack.EMPTY;
        ItemStack h=iter.hasNext()?iter.next():ItemStack.EMPTY;
        ItemStack[] ar={h,c,l,f};
        boolean any=false; for(ItemStack s:ar)if(!s.isEmpty()){any=true;break;}
        if(!any) return cursorY;
        int tw=ar.length*SZ+(ar.length-1)*GAP;
        float sx=cx-tw/2f, ry=cursorY-SZ-2;
        for (int i=0;i<ar.length;i++) {
            if(ar[i].isEmpty()) continue;
            int ix=(int)(sx+i*(SZ+GAP)),iy=(int)ry;
            ctx.fill(ix-PAD,iy-PAD,ix+SZ+PAD,iy+SZ+PAD,rgba(10,10,10,170));
            ctx.drawItem(ar[i],ix,iy);
            ctx.drawItemWithoutEntity(ar[i],ix,iy);
        }
        return ry;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  ПРОЕКЦИЯ
    // ══════════════════════════════════════════════════════════════════════════
    private float[] proj(MinecraftClient mc, Vec3d world) {
        Vec3d r = world.subtract(savedCam);
        Vector4f v = new Vector4f((float)r.x,(float)r.y,(float)r.z,1f);
        new Matrix4f(savedMV).transform(v);
        if (v.z > -0.001f) return null;
        Vector4f c = new Vector4f(v);
        new Matrix4f(savedProj).transform(c);
        if (Math.abs(c.w) < 0.0001f) return null;
        float nx= c.x/c.w, ny=-c.y/c.w;
        if (nx<-2||nx>2||ny<-2||ny>2) return null;
        int sw=mc.getWindow().getScaledWidth(), sh=mc.getWindow().getScaledHeight();
        return new float[]{(nx+1f)/2f*sw,(ny+1f)/2f*sh};
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  ХЕЛПЕРЫ
    // ══════════════════════════════════════════════════════════════════════════
    private String enchantShortName(String full) {
        Map<String,String> map = new LinkedHashMap<>();
        map.put("Sharpness","Sharp"); map.put("Smite","Smite");
        map.put("Bane of Arthropods","BoA"); map.put("Knockback","KnockB");
        map.put("Fire Aspect","FireAsp"); map.put("Looting","Loot");
        map.put("Sweeping Edge","Sweep"); map.put("Efficiency","Eff");
        map.put("Silk Touch","Silk"); map.put("Fortune","Fort");
        map.put("Power","Power"); map.put("Punch","Punch");
        map.put("Flame","Flame"); map.put("Infinity","Inf");
        map.put("Protection","Prot"); map.put("Fire Protection","FireP");
        map.put("Blast Protection","BlastP"); map.put("Projectile Protection","ProjP");
        map.put("Feather Falling","Feather"); map.put("Respiration","Resp");
        map.put("Aqua Affinity","AquaA"); map.put("Thorns","Thorns");
        map.put("Depth Strider","DepthS"); map.put("Frost Walker","FrostW");
        map.put("Mending","Mend"); map.put("Unbreaking","Unbr");
        map.put("Curse of Binding","Bind!"); map.put("Curse of Vanishing","Van!");
        map.put("Soul Speed","Soul"); map.put("Swift Sneak","Sneak");
        map.put("Channeling","Chan"); map.put("Loyalty","Loyal");
        map.put("Riptide","Ript"); map.put("Impaling","Impl");
        map.put("Multishot","Multi"); map.put("Piercing","Pierc");
        map.put("Quick Charge","QChg"); map.put("Wind Burst","Wind");
        map.put("Breach","Breach"); map.put("Density","Dense");
        for (var entry : map.entrySet())
            if (full.contains(entry.getKey())) return entry.getValue();
        return full.length() > 5 ? full.substring(0,5) : full;
    }

    private String toRoman(int n) {
        return switch(n){
            case 1->"I"; case 2->"II"; case 3->"III"; case 4->"IV"; case 5->"V";
            case 6->"VI"; case 7->"VII"; case 8->"VIII"; case 9->"IX"; case 10->"X";
            default->String.valueOf(n);
        };
    }

    private String effectAbbr(StatusEffect e) {
        if(e==StatusEffects.SPEED.value())               return "SPD";
        if(e==StatusEffects.SLOWNESS.value())            return "SLW";
        if(e==StatusEffects.HASTE.value())               return "HST";
        if(e==StatusEffects.MINING_FATIGUE.value())      return "FAT";
        if(e==StatusEffects.STRENGTH.value())            return "STR";
        if(e==StatusEffects.INSTANT_HEALTH.value())      return "IHP";
        if(e==StatusEffects.INSTANT_DAMAGE.value())      return "IDM";
        if(e==StatusEffects.JUMP_BOOST.value())          return "JMP";
        if(e==StatusEffects.NAUSEA.value())              return "NAU";
        if(e==StatusEffects.REGENERATION.value())        return "REG";
        if(e==StatusEffects.RESISTANCE.value())          return "RES";
        if(e==StatusEffects.FIRE_RESISTANCE.value())     return "FIR";
        if(e==StatusEffects.WATER_BREATHING.value())     return "WTR";
        if(e==StatusEffects.INVISIBILITY.value())        return "INV";
        if(e==StatusEffects.BLINDNESS.value())           return "BLD";
        if(e==StatusEffects.NIGHT_VISION.value())        return "NVS";
        if(e==StatusEffects.HUNGER.value())              return "HNG";
        if(e==StatusEffects.WEAKNESS.value())            return "WKN";
        if(e==StatusEffects.POISON.value())              return "PSN";
        if(e==StatusEffects.WITHER.value())              return "WTH";
        if(e==StatusEffects.HEALTH_BOOST.value())        return "HBT";
        if(e==StatusEffects.ABSORPTION.value())          return "ABS";
        if(e==StatusEffects.SATURATION.value())          return "SAT";
        if(e==StatusEffects.GLOWING.value())             return "GLW";
        if(e==StatusEffects.LEVITATION.value())          return "LEV";
        if(e==StatusEffects.LUCK.value())                return "LCK";
        if(e==StatusEffects.UNLUCK.value())              return "ULK";
        if(e==StatusEffects.SLOW_FALLING.value())        return "SLF";
        if(e==StatusEffects.CONDUIT_POWER.value())       return "CDP";
        if(e==StatusEffects.DOLPHINS_GRACE.value())      return "DLF";
        if(e==StatusEffects.BAD_OMEN.value())            return "BOM";
        if(e==StatusEffects.HERO_OF_THE_VILLAGE.value()) return "HRO";
        if(e==StatusEffects.DARKNESS.value())            return "DRK";
        String s=e.getName().getString();
        return s.length()>=3?s.substring(0,3).toUpperCase():s.toUpperCase();
    }

    private String effectTime(StatusEffectInstance i) {
        int t=i.getDuration();
        if(t==StatusEffectInstance.INFINITE) return "∞";
        int s=t/20, m=s/60; s=s%60;
        return m>0?String.format("%d:%02d",m,s):String.format("0:%02d",s);
    }

    private static void drawBorder(DrawContext ctx,int x1,int y1,int x2,int y2,int col){
        ctx.fill(x1,y1,x2,y1+1,col); ctx.fill(x1,y2-1,x2,y2,col);
        ctx.fill(x1,y1,x1+1,y2,col); ctx.fill(x2-1,y1,x2,y2,col);
    }

    private boolean shouldTarget(LivingEntity e) {
        if(e instanceof PlayerEntity)  return playersSetting.getValue();
        if(e instanceof HostileEntity) return mobsSetting.getValue();
        if(e instanceof MobEntity)     return animalsSetting.getValue();
        return false;
    }

    private int[] boxColor(LivingEntity e) {
        // Rainbow режим — либо выбран вручную, либо активна rainbow-тема ClickGUI
        ClickGUI.ClickGUIScreen.Theme theme = ClickGUI.ClickGUIScreen.activeTheme();
        boolean isRainbow = colorModeSetting.getValue() == BoxColor.RAINBOW || theme.rainbow;
        if (isRainbow) {
            int c = rainbowColor((float)(System.currentTimeMillis() % 1000) / 1000f);
            return new int[]{(c>>16)&0xFF,(c>>8)&0xFF,c&0xFF};
        }
        return switch(colorModeSetting.getValue()) {
            case HEALTH -> {
                float hp=e.getHealth()/e.getMaxHealth();
                if(hp>0.5f) yield new int[]{80,220,80};
                if(hp>0.25f) yield new int[]{255,190,0};
                yield new int[]{255,55,55};
            }
            case TEAM -> {
                if(e instanceof PlayerEntity p && p.getScoreboardTeam()!=null) {
                    var tc=p.getScoreboardTeam().getColor();
                    int pk=tc.getColorValue()!=null?tc.getColorValue():0x8250ff;
                    yield new int[]{(pk>>16)&0xFF,(pk>>8)&0xFF,pk&0xFF};
                }
                yield new int[]{(theme.color1>>16)&0xFF,(theme.color1>>8)&0xFF,theme.color1&0xFF};
            }
            default -> {
                // THEME режим: для 2-цветных и 3-цветных тем цвет рамки меняется по здоровью
                float hp = e.getHealth() / Math.max(1f, e.getMaxHealth());
                int ac;
                if (theme.threeTone) {
                    // 3-цветная: зелёный → жёлтый → красный через цвета темы
                    ac = hp > 0.66f ? getAccent() : hp > 0.33f ? getAccent2() : getAccent3();
                } else if (theme.twoTone) {
                    ac = hp > 0.5f ? getAccent() : getAccent2();
                } else {
                    ac = getAccent();
                }
                yield new int[]{(ac>>16)&0xFF,(ac>>8)&0xFF,ac&0xFF};
            }
        };
    }

    private static void ln(BufferBuilder b, Matrix4f m,
                           float x1,float y1,float z1,float x2,float y2,float z2,
                           int r,int g,int bv,int a) {
        b.vertex(m,x1,y1,z1).color(r,g,bv,a);
        b.vertex(m,x2,y2,z2).color(r,g,bv,a);
    }

    /** Радужное ребро — цвет зависит от offset */
    private static void lnRainbow(BufferBuilder b, Matrix4f m,
                                  float x1,float y1,float z1,
                                  float x2,float y2,float z2, float t) {
        int c = rainbowColor(t);
        int r=(c>>16)&0xFF, g=(c>>8)&0xFF, bv=c&0xFF;
        b.vertex(m,x1,y1,z1).color(r,g,bv,220);
        b.vertex(m,x2,y2,z2).color(r,g,bv,220);
    }

    static int rgba(int r,int g,int b,int a){return(a<<24)|(r<<16)|(g<<8)|b;}
}