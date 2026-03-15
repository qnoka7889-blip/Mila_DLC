package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.DrawContext;
import java.util.*;

public class KillAura extends Module {

    public enum AuraMode {
        LEGIT("Legit"), UNLEGIT("Unlegit"), SILENT("Silent");
        final String n; AuraMode(String n){this.n=n;} @Override public String toString(){return n;}
    }
    public enum TargetPriority {
        DISTANCE("Distance"), HEALTH("Health"), ARMOR("Armor");
        final String n; TargetPriority(String n){this.n=n;} @Override public String toString(){return n;}
    }
    public enum ParticleStyle {
        STARS("Stars"), RINGS("Rings"), NONE("None");
        final String n; ParticleStyle(String n){this.n=n;} @Override public String toString(){return n;}
    }
    public enum AntiCheat {
        AUTO("Auto"), MATRIX("Matrix"), GRIM("Grim"), VANILLA("Vanilla");
        final String n; AntiCheat(String n){this.n=n;} @Override public String toString(){return n;}
    }
    private enum CritState { IDLE, SPRINT_OFF, JUMP, WAIT_PEAK, FALLING, COOLDOWN }
    private enum StrafeDir { LEFT, RIGHT }

    private final Setting<Double>         rangeSetting;
    private final Setting<Integer>        delaySetting;
    private final Setting<Boolean>        playersSetting;
    private final Setting<Boolean>        mobsSetting;
    private final Setting<Boolean>        animalsSetting;
    private final Setting<Boolean>        targetHUDSetting;
    private final Setting<Boolean>        onlyCritsSetting;
    private final Setting<AuraMode>       modeSetting;
    private final Setting<Boolean>        particlesSetting;
    private final Setting<ParticleStyle>  particleStyleSetting;
    private final Setting<TargetPriority> prioritySetting;
    private final Setting<Boolean>        friendSystemSetting;
    private final Setting<Double>         smoothingSetting;
    private final Setting<AntiCheat>      antiCheatSetting;
    private final Setting<Boolean>        strafeSetting;
    private final Setting<Double>         strafeSpeedSetting;
    private final Setting<Boolean>        speedSetting;
    private final Setting<Double>         speedValueSetting;
    private final Setting<Boolean>        crosshairSetting;

    private LivingEntity target      = null;
    private int          attackTicks = 0;
    private final Random random      = new Random();

    private CritState critState      = CritState.IDLE;
    private int       critCooldown   = 0;
    private int       sprintOffTicks = 0;
    private int       jumpWatchdog   = 0;
    private int       peakWatchdog   = 0;
    private boolean   wasSprintingBeforeCrit = false;
    private int       sprintRestoreDelay     = 0;

    private float savedYaw = 0, savedPitch = 0;

    private AntiCheat detectedAC   = AntiCheat.GRIM;
    private int       acCheckTimer = 0;
    private static final int AC_CHECK_INTERVAL = 200;

    private StrafeDir strafeDir   = StrafeDir.LEFT;
    private int       strafeTicks = 0;
    private static final int STRAFE_SWITCH = 14;

    private static final Set<UUID>   friends     = new HashSet<>();
    private static final Set<String> friendNames = new HashSet<>();
    private boolean friendKeyPressed = false;

    private final List<float[]> particles = new ArrayList<>();

    private static final int[][] THEME_COLORS = {
            { rgba(130,80,255,255),  rgba(200,80,255,255)  },
            { rgba(0,200,220,255),   rgba(0,160,255,255)   },
            { rgba(255,60,120,255),  rgba(255,120,60,255)  },
            { rgba(230,180,0,255),   rgba(255,220,80,255)  },
            { rgba(50,200,80,255),   rgba(100,255,120,255) },
            { rgba(255,150,190,255), rgba(255,100,160,255) },
            { rgba(180,180,200,255), rgba(230,230,240,255) },
    };
    private static int themeAccent() {
        try { int t=ClickGUI.ClickGUIScreen.currentTheme; return THEME_COLORS[MathHelper.clamp(t,0,THEME_COLORS.length-1)][0]; }
        catch(Exception e){ return rgba(130,80,255,255); }
    }
    private static int themeAccent2() {
        try { int t=ClickGUI.ClickGUIScreen.currentTheme; return THEME_COLORS[MathHelper.clamp(t,0,THEME_COLORS.length-1)][1]; }
        catch(Exception e){ return rgba(200,80,255,255); }
    }

    public KillAura() {
        super("KillAura", GLFW.GLFW_KEY_K, Category.COMBAT);
        rangeSetting         = new Setting<>("Range",        4.2,  1.0, 6.0);
        delaySetting         = new Setting<>("Delay",        8,    1,   20);
        playersSetting       = new Setting<>("Players",      true);
        mobsSetting          = new Setting<>("Mobs",         true);
        animalsSetting       = new Setting<>("Animals",      false);
        targetHUDSetting     = new Setting<>("TargetHUD",    true);
        onlyCritsSetting     = new Setting<>("OnlyCrits",    true);
        modeSetting          = new Setting<>("Mode",         AuraMode.LEGIT);
        particlesSetting     = new Setting<>("Particles",    true);
        particleStyleSetting = new Setting<>("PStyle",       ParticleStyle.STARS);
        prioritySetting      = new Setting<>("Priority",     TargetPriority.DISTANCE);
        friendSystemSetting  = new Setting<>("FriendSystem", true);
        smoothingSetting     = new Setting<>("Smoothing",    3.0,  1.0, 10.0);
        antiCheatSetting     = new Setting<>("AntiCheat",    AntiCheat.AUTO);
        strafeSetting        = new Setting<>("Strafe",       false);
        strafeSpeedSetting   = new Setting<>("StrafeSpd",   0.28, 0.05, 0.6);
        speedSetting         = new Setting<>("Speed",        false);
        speedValueSetting    = new Setting<>("SpeedVal",     1.3,  1.0,  2.5);
        crosshairSetting     = new Setting<>("Crosshair",    true);
        SettingManager.register(this,
                rangeSetting, delaySetting, playersSetting, mobsSetting, animalsSetting,
                targetHUDSetting, onlyCritsSetting, modeSetting,
                particlesSetting, particleStyleSetting,
                prioritySetting, friendSystemSetting, smoothingSetting,
                antiCheatSetting, strafeSetting, strafeSpeedSetting,
                speedSetting, speedValueSetting, crosshairSetting);
    }

    @Override public void onEnable() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        WorldRenderEvents.LAST.register(this::onRenderWorld);
        HudRenderCallback.EVENT.register(this::onHudRender);
        detectedAC = AntiCheat.GRIM; acCheckTimer = 0;
    }

    @Override public void onDisable() {
        target = null; critState = CritState.IDLE; strafeTicks = 0;
        particles.clear(); restoreRotation();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) mc.player.setSprinting(false);
    }

    // ── HUD ──────────────────────────────────────────

    private void onHudRender(DrawContext ctx, net.minecraft.client.render.RenderTickCounter rtc) {
        if (!isToggled() || !targetHUDSetting.getValue() || target == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        int accent=themeAccent(), accent2=themeAccent2();
        int aR=(accent>>16)&0xFF, aG=(accent>>8)&0xFF, aB=accent&0xFF;
        int sw=mc.getWindow().getScaledWidth(), sh=mc.getWindow().getScaledHeight();
        int pw=204, ph=70, px=sw/2-pw/2, py=sh-ph-58;
        ctx.fill(px,py,px+pw,py+ph, rgba(8,8,18,220));
        ctx.fill(px,py,px+pw,py+2, accent);
        ctx.fill(px,py,px+2,py+ph, accent2);
        ctx.fill(px+2,py,px+pw,py+18, rgba(aR,aG,aB,18));
        ctx.drawText(mc.textRenderer, target.getName().getString(), px+8, py+5, 0xFFFFFFFF, true);
        float hp=target.getHealth()/target.getMaxHealth();
        int barW=pw-16, bx=px+8, by=py+20;
        ctx.fill(bx,by,bx+barW,by+5, rgba(20,20,32,255));
        int hpCol=hp>0.5f?rgba(70,210,70,255):hp>0.25f?rgba(255,185,0,255):rgba(240,50,50,255);
        ctx.fill(bx,by,bx+(int)(barW*hp),by+5, hpCol);
        ctx.drawText(mc.textRenderer, String.format("%.1f / %.1f HP",target.getHealth(),target.getMaxHealth()), bx,by+8, rgba(200,200,215,255), true);
        AntiCheat ac=effectiveAC();
        String acLabel=antiCheatSetting.getValue()==AntiCheat.AUTO?"Auto["+ac.name()+"]":ac.name();
        ctx.drawText(mc.textRenderer, modeSetting.getValue()+" | "+acLabel, px+8,py+ph-24, accent, true);
        boolean isCrit=canCritical(mc.player);
        String critStr=onlyCritsSetting.getValue()?(isCrit?"§aCrit: ":"§7Crit: ")+critState.name():"NoCrit";
        ctx.drawText(mc.textRenderer, critStr, px+8,py+ph-13, rgba(100,200,255,255), true);
        String dist=String.format("%.1fm",mc.player.distanceTo(target));
        ctx.drawText(mc.textRenderer, dist, px+pw-mc.textRenderer.getWidth(dist)-8,py+ph-13, rgba(140,140,165,255), true);
        int ix=px+pw-8;
        if(speedSetting.getValue()){String s="SPD";ix-=mc.textRenderer.getWidth(s)+2;ctx.drawText(mc.textRenderer,s,ix,py+5,rgba(80,220,255,255),true);}
        if(strafeSetting.getValue()){String s="STR";ix-=mc.textRenderer.getWidth(s)+4;ctx.drawText(mc.textRenderer,s,ix,py+5,rgba(255,200,80,255),true);}
    }

    // ── MAIN TICK ────────────────────────────────────

    @Override
    public void onUpdate() {

    }

    public void onTick(MinecraftClient mc) {
        if (!isToggled() || mc.player==null || mc.world==null) return;
        ClientPlayerEntity player = mc.player;
        tickACDetect(mc);
        if (friendSystemSetting.getValue()) {
            boolean fKey=GLFW.glfwGetKey(mc.getWindow().getHandle(),GLFW.GLFW_KEY_V)==GLFW.GLFW_PRESS;
            if (fKey&&!friendKeyPressed) {
                friendKeyPressed=true;
                if (target instanceof PlayerEntity p) {
                    if(friends.contains(p.getUuid())){friends.remove(p.getUuid());friendNames.remove(p.getName().getString());chat(mc,"§cRemoved: "+p.getName().getString());}
                    else{friends.add(p.getUuid());friendNames.add(p.getName().getString());chat(mc,"§aAdded: "+p.getName().getString());}
                }
            } else if (!fKey) friendKeyPressed=false;
        }
        target = findTarget(mc, player);
        if (target==null) { restoreRotation(); particles.clear(); critState=CritState.IDLE; strafeTicks=0; return; }
        if (particlesSetting.getValue()&&particleStyleSetting.getValue()!=ParticleStyle.NONE) {
            particles.removeIf(p->p[3]>=p[4]);
            for(float[] p:particles) p[3]++;
            if(random.nextInt(3)==0) spawnParticle(target);
        }
        float[] rot=computeRotation(player, target);
        applyRotation(mc, player, rot);
        if (strafeSetting.getValue()) tickStrafe(player);
        if (speedSetting.getValue()) tickSpeed(player);
        if (sprintRestoreDelay>0) {
            sprintRestoreDelay--;
            if(sprintRestoreDelay==0&&wasSprintingBeforeCrit){player.setSprinting(true);wasSprintingBeforeCrit=false;}
        }
        attackTicks++;
        boolean inRange=player.distanceTo(target)<=rangeSetting.getValue();
        if (onlyCritsSetting.getValue()) { if(inRange) tickCritMachine(mc,player,rot); else critState=CritState.IDLE; }
        else { if(attackTicks>=delaySetting.getValue()&&inRange) doAttack(mc,player,rot,false); }
    }

    // ── AUTO AC DETECT ───────────────────────────────

    private void tickACDetect(MinecraftClient mc) {
        if (antiCheatSetting.getValue()!=AntiCheat.AUTO) { detectedAC=antiCheatSetting.getValue(); return; }
        if (++acCheckTimer<AC_CHECK_INTERVAL) return;
        acCheckTimer=0;
        try {
            var entry=mc.getCurrentServerEntry();
            if(entry==null){detectedAC=AntiCheat.VANILLA;return;}
            String motd=(entry.address+" "+(entry.label!=null?entry.label.getString():"")).toLowerCase();
            if(motd.contains("matrix")||motd.contains("aternos")||motd.contains("minelatino")){
                if(detectedAC!=AntiCheat.MATRIX){detectedAC=AntiCheat.MATRIX;chat(mc,"§e[KillAura] §7AC: §cMatrix");}
                return;
            }
            if(motd.contains("grim")||motd.contains("hypixel")||motd.contains("minemen")||motd.contains("pika")){
                if(detectedAC!=AntiCheat.GRIM){detectedAC=AntiCheat.GRIM;chat(mc,"§e[KillAura] §7AC: §bGrim");}
                return;
            }
            if(mc.player!=null&&mc.player.networkHandler!=null){
                var pe=mc.player.networkHandler.getPlayerListEntry(mc.player.getUuid());
                if(pe!=null){
                    AntiCheat guess=pe.getLatency()<50?AntiCheat.MATRIX:AntiCheat.GRIM;
                    if(detectedAC!=guess){detectedAC=guess;chat(mc,"§e[KillAura] §7AC guess: §f"+guess.name());}
                }
            }
        } catch(Exception ignored){}
    }
    private AntiCheat effectiveAC(){ return antiCheatSetting.getValue()==AntiCheat.AUTO?detectedAC:antiCheatSetting.getValue(); }

    // ── CRIT SYSTEM ──────────────────────────────────
    // Объединение из Aura.java и AuraOld.java:
    // yDiff-трик, fallDistance, статус-эффекты, лестница, вода, лава, пассажир, полёт

    private boolean canCritical(ClientPlayerEntity player) {
        if (!onlyCritsSetting.getValue()) return true;
        if (player==null) return false;
        // yDiff-трик из AuraOld и Aura (vanilla-крит по дробной части Y)
        double yDiff = (double)((int)player.getY()) - player.getY();
        if ((yDiff==-0.01250004768371582 || yDiff==-0.1875) && !player.isSneaking()) return true;
        // В воздухе и падаем — стандартный крит
        if (!player.isOnGround() && player.fallDistance>0.0f) return true;
        // Статус-эффекты из обоих скриптов
        if (player.hasStatusEffect(StatusEffects.BLINDNESS))    return true;
        if (player.hasStatusEffect(StatusEffects.LEVITATION))   return true;
        if (player.hasStatusEffect(StatusEffects.SLOW_FALLING)) return true;
        // Особые состояния
        if (player.isInLava())               return true;
        if (player.isInFluid())              return true;
        if (player.isClimbing())             return true;
        if (player.hasVehicle())             return true;
        if (player.getAbilities().flying)    return true;
        return false;
    }

    private void tickCritMachine(MinecraftClient mc, ClientPlayerEntity player, float[] rot) {
        // Если canCritical уже true (yDiff-трик, вода, эффекты и т.д.) — бьём сразу
        if (canCritical(player) && critState==CritState.IDLE && player.fallDistance==0f) {
            if (attackTicks>=delaySetting.getValue()) { doAttack(mc,player,rot,true); critState=CritState.COOLDOWN; critCooldown=delaySetting.getValue()+random.nextInt(3); }
            return;
        }
        int sprintOff=switch(effectiveAC()){case MATRIX->3;case GRIM->2;default->1;};
        int restore  =switch(effectiveAC()){case MATRIX->3;case GRIM->2;default->1;};
        switch(critState) {
            case IDLE -> {
                jumpWatchdog=0; peakWatchdog=0;
                if(!player.isOnGround()) return;
                if(critCooldown>0){critCooldown--;return;}
                wasSprintingBeforeCrit=player.isSprinting();
                player.setSprinting(false);
                sprintOffTicks=sprintOff; critState=CritState.SPRINT_OFF;
            }
            case SPRINT_OFF -> {
                player.setSprinting(false);
                if(--sprintOffTicks>0) return;
                player.jump(); jumpWatchdog=20; critState=CritState.JUMP;
            }
            case JUMP -> {
                player.setSprinting(false);
                if(--jumpWatchdog<=0){critState=CritState.IDLE;return;}
                if(!player.isOnGround()&&player.getVelocity().y>0.01){peakWatchdog=20;critState=CritState.WAIT_PEAK;}
            }
            case WAIT_PEAK -> {
                player.setSprinting(false);
                if(--peakWatchdog<=0){critState=CritState.IDLE;return;}
                if(player.getVelocity().y<=0&&!player.isOnGround()) critState=CritState.FALLING;
            }
            case FALLING -> {
                if(!player.isOnGround()){doAttack(mc,player,rot,true);sprintRestoreDelay=restore;critState=CritState.COOLDOWN;}
                else critState=CritState.IDLE;
            }
            case COOLDOWN -> { if(player.isOnGround()){critState=CritState.IDLE;critCooldown=delaySetting.getValue()+random.nextInt(3);} }
        }
    }

    private void doAttack(MinecraftClient mc, ClientPlayerEntity player, float[] rot, boolean fromCrit) {
        if(!fromCrit){wasSprintingBeforeCrit=player.isSprinting();player.setSprinting(false);sprintRestoreDelay=2;}
        player.swingHand(Hand.MAIN_HAND);
        mc.interactionManager.attackEntity(player, target);
        attackTicks=0;
    }

    // ── STRAFE ───────────────────────────────────────

    private void tickStrafe(ClientPlayerEntity player) {
        if(++strafeTicks>=STRAFE_SWITCH){strafeTicks=0;strafeDir=(strafeDir==StrafeDir.LEFT)?StrafeDir.RIGHT:StrafeDir.LEFT;}
        double speed=strafeSpeedSetting.getValue();
        double angle=Math.toRadians(player.getYaw()+(strafeDir==StrafeDir.LEFT?-90.0:90.0));
        Vec3d vel=player.getVelocity();
        player.setVelocity(vel.x+Math.sin(angle)*speed*0.08, vel.y, vel.z-Math.cos(angle)*speed*0.08);
    }

    // ── SPEED ─────────────────────────────────────────

    private void tickSpeed(ClientPlayerEntity player) {
        if(!player.isOnGround()) return;
        double mult=speedValueSetting.getValue();
        double mx=-Math.sin(Math.toRadians(player.getYaw()))*mult*0.09;
        double mz= Math.cos(Math.toRadians(player.getYaw()))*mult*0.09;
        Vec3d vel=player.getVelocity();
        player.setVelocity(vel.x*0.6+mx, vel.y, vel.z*0.6+mz);
        player.setSprinting(true);
    }

    // ── ROTATION ──────────────────────────────────────

    private float[] computeRotation(ClientPlayerEntity player, LivingEntity t) {
        Vec3d eye=player.getEyePos(), tEye=t.getEyePos();
        double dx=tEye.x-eye.x, dy=tEye.y-eye.y, dz=tEye.z-eye.z;
        double dist2d=Math.sqrt(dx*dx+dz*dz);
        float baseYaw=(float)(Math.toDegrees(Math.atan2(dz,dx)))-90f;
        float basePitch=(float)(-Math.toDegrees(Math.atan2(dy,dist2d)));
        if(modeSetting.getValue()==AuraMode.LEGIT){
            float smooth=smoothingSetting.getValue().floatValue();
            float yaw=lerpAngle(player.getYaw(),baseYaw,1f/smooth)+(float)(random.nextGaussian()*0.12);
            float pitch=lerpAngle(player.getPitch(),basePitch,1f/smooth)+(float)(random.nextGaussian()*0.08);
            return new float[]{yaw,MathHelper.clamp(pitch,-90f,90f)};
        }
        return new float[]{baseYaw,MathHelper.clamp(basePitch,-90f,90f)};
    }

    private void applyRotation(MinecraftClient mc, ClientPlayerEntity player, float[] rot) {
        switch(modeSetting.getValue()){
            case SILENT -> {savedYaw=player.getYaw();savedPitch=player.getPitch();player.setYaw(rot[0]);player.setPitch(rot[1]);mc.execute(this::restoreRotation);}
            case LEGIT,UNLEGIT -> {player.setYaw(rot[0]);player.setPitch(rot[1]);player.headYaw=rot[0];}
        }
    }
    private void restoreRotation(){
        MinecraftClient c=MinecraftClient.getInstance();
        if(c.player!=null&&modeSetting.getValue()==AuraMode.SILENT){c.player.setYaw(savedYaw);c.player.setPitch(savedPitch);}
    }

    // ── TARGET FINDER ─────────────────────────────────

    private LivingEntity findTarget(MinecraftClient mc, ClientPlayerEntity player){
        double range=rangeSetting.getValue();
        List<LivingEntity> candidates=new ArrayList<>();
        mc.world.getEntities().forEach(e->{
            if(!(e instanceof LivingEntity le)||le==player||!le.isAlive()||le.distanceTo(player)>range) return;
            if(friendSystemSetting.getValue()&&le instanceof PlayerEntity p&&friends.contains(p.getUuid())) return;
            if(le instanceof PlayerEntity&&playersSetting.getValue()) candidates.add(le);
            else if(le instanceof HostileEntity&&mobsSetting.getValue()) candidates.add(le);
            else if(le instanceof AnimalEntity&&animalsSetting.getValue()) candidates.add(le);
        });
        if(candidates.isEmpty()) return null;
        return switch(prioritySetting.getValue()){
            case HEALTH->candidates.stream().min(Comparator.comparingDouble(LivingEntity::getHealth)).orElse(null);
            case ARMOR->candidates.stream().min(Comparator.comparingDouble(LivingEntity::getArmor)).orElse(null);
            default->candidates.stream().min(Comparator.comparingDouble(player::distanceTo)).orElse(null);
        };
    }

    // ── WORLD RENDER ──────────────────────────────────
    // ФИКС ЖЁЛТОГО ЭКРАНА: try/finally гарантирует восстановление состояния GL

    private void onRenderWorld(WorldRenderContext wrc){
        if(!isToggled()||target==null) return;
        MatrixStack ms=wrc.matrixStack();
        Vec3d camPos=wrc.camera().getPos();
        ms.push();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);
            // Частицы
            if(particlesSetting.getValue()&&!particles.isEmpty()){
                Tessellator tess=Tessellator.getInstance();
                BufferBuilder buf=tess.begin(VertexFormat.DrawMode.QUADS,VertexFormats.POSITION_COLOR);
                for(float[] p:particles){
                    float age=p[3],maxAge=p[4],alpha=(1f-age/maxAge)*0.8f,size=p[7]*(1f-age/maxAge*0.5f);
                    double wx=p[0]-camPos.x,wy=p[1]-camPos.y,wz=p[2]-camPos.z;
                    int pr=(int)p[5],pg=(int)p[6],pb=(int)p[7],al=(int)(alpha*255);
                    ms.push(); ms.translate(wx,wy,wz);
                    Matrix4f mat=ms.peek().getPositionMatrix();
                    buf.vertex(mat,-size,-size,0).color(pr,pg,pb,al);
                    buf.vertex(mat,-size, size,0).color(pr,pg,pb,al);
                    buf.vertex(mat, size, size,0).color(pr,pg,pb,al);
                    buf.vertex(mat, size,-size,0).color(pr,pg,pb,al);
                    ms.pop();
                }
                BufferRenderer.drawWithGlobalProgram(buf.end());
            }
            renderESPBox(ms, camPos, target);
            if(crosshairSetting.getValue()) renderCrosshair(ms, camPos, target);
        } finally {
            // ВСЕГДА восстанавливаем GL — это фикс жёлтого экрана
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
        ms.pop();
    }

    private void renderESPBox(MatrixStack ms, Vec3d cam, LivingEntity e){
        Box b=e.getBoundingBox();
        float x1=(float)(b.minX-cam.x),y1=(float)(b.minY-cam.y),z1=(float)(b.minZ-cam.z);
        float x2=(float)(b.maxX-cam.x),y2=(float)(b.maxY-cam.y),z2=(float)(b.maxZ-cam.z);
        int acc=themeAccent(),er=(acc>>16)&0xFF,eg=(acc>>8)&0xFF,eb=acc&0xFF,ea=215;
        RenderSystem.lineWidth(1.5f);
        Tessellator tess=Tessellator.getInstance();
        BufferBuilder buf=tess.begin(VertexFormat.DrawMode.DEBUG_LINES,VertexFormats.POSITION_COLOR);
        Matrix4f mat=ms.peek().getPositionMatrix();
        line(buf,mat,x1,y1,z1,x2,y1,z1,er,eg,eb,ea); line(buf,mat,x2,y1,z1,x2,y1,z2,er,eg,eb,ea);
        line(buf,mat,x2,y1,z2,x1,y1,z2,er,eg,eb,ea); line(buf,mat,x1,y1,z2,x1,y1,z1,er,eg,eb,ea);
        line(buf,mat,x1,y2,z1,x2,y2,z1,er,eg,eb,ea); line(buf,mat,x2,y2,z1,x2,y2,z2,er,eg,eb,ea);
        line(buf,mat,x2,y2,z2,x1,y2,z2,er,eg,eb,ea); line(buf,mat,x1,y2,z2,x1,y2,z1,er,eg,eb,ea);
        line(buf,mat,x1,y1,z1,x1,y2,z1,er,eg,eb,ea); line(buf,mat,x2,y1,z1,x2,y2,z1,er,eg,eb,ea);
        line(buf,mat,x2,y1,z2,x2,y2,z2,er,eg,eb,ea); line(buf,mat,x1,y1,z2,x1,y2,z2,er,eg,eb,ea);
        BufferRenderer.drawWithGlobalProgram(buf.end());
    }

    private void renderCrosshair(MatrixStack ms, Vec3d cam, LivingEntity e){
        Box b=e.getBoundingBox();
        double cx=(b.minX+b.maxX)/2.0-cam.x, cy=(b.minY+b.maxY)/2.0-cam.y, cz=(b.minZ+b.maxZ)/2.0-cam.z;
        float size=0.20f;
        int acc=themeAccent2(),cr=(acc>>16)&0xFF,cg=(acc>>8)&0xFF,cb2=acc&0xFF;
        ms.push();
        ms.translate(cx,cy,cz);
        double angY=Math.atan2(cx,cz), len=Math.sqrt(cx*cx+cz*cz), angX=-Math.atan2(cy,len);
        ms.multiply(new org.joml.Quaternionf().rotationY((float)angY));
        ms.multiply(new org.joml.Quaternionf().rotationX((float)angX));
        Matrix4f mat=ms.peek().getPositionMatrix();
        RenderSystem.lineWidth(2.0f);
        Tessellator tess=Tessellator.getInstance();
        BufferBuilder buf=tess.begin(VertexFormat.DrawMode.DEBUG_LINES,VertexFormats.POSITION_COLOR);
        buf.vertex(mat,-size,0,0).color(cr,cg,cb2,255); buf.vertex(mat,size,0,0).color(cr,cg,cb2,255);
        buf.vertex(mat,0,-size,0).color(cr,cg,cb2,255); buf.vertex(mat,0,size,0).color(cr,cg,cb2,255);
        BufferRenderer.drawWithGlobalProgram(buf.end());
        float s2=size*0.55f;
        RenderSystem.lineWidth(1.5f);
        buf=tess.begin(VertexFormat.DrawMode.DEBUG_LINES,VertexFormats.POSITION_COLOR);
        buf.vertex(mat,-s2,-s2,0).color(cr,cg,cb2,160); buf.vertex(mat,s2,s2,0).color(cr,cg,cb2,160);
        buf.vertex(mat,s2,-s2,0).color(cr,cg,cb2,160);  buf.vertex(mat,-s2,s2,0).color(cr,cg,cb2,160);
        BufferRenderer.drawWithGlobalProgram(buf.end());
        ms.pop();
    }

    private void spawnParticle(LivingEntity t){
        Vec3d pos=t.getPos().add(0,t.getHeight()/2.0,0);
        float[] p=new float[8];
        double angle=random.nextDouble()*Math.PI*2, rad=0.3+random.nextDouble()*0.5;
        p[0]=(float)(pos.x+Math.cos(angle)*rad); p[1]=(float)(pos.y+(random.nextFloat()-0.5f)); p[2]=(float)(pos.z+Math.sin(angle)*rad);
        p[3]=0; p[4]=30+random.nextInt(30);
        switch(particleStyleSetting.getValue()){
            case STARS->{p[5]=255;p[6]=220;p[7]=80;} case RINGS->{p[5]=100;p[6]=200;p[7]=255;} default->{p[5]=200;p[6]=150;p[7]=255;}
        }
        particles.add(p);
    }

    private static void line(BufferBuilder buf,Matrix4f mat,float x1,float y1,float z1,float x2,float y2,float z2,int r,int g,int b,int a){
        buf.vertex(mat,x1,y1,z1).color(r,g,b,a); buf.vertex(mat,x2,y2,z2).color(r,g,b,a);
    }
    static float lerpAngle(float from,float to,float t){return from+wrapAngle(to-from)*t;}
    static float wrapAngle(double a){a%=360;if(a>=180)a-=360;if(a<-180)a+=360;return(float)a;}
    static int rgba(int r,int g,int b,int a){return(a<<24)|(r<<16)|(g<<8)|b;}
    static void chat(MinecraftClient mc,String msg){if(mc.player!=null)mc.player.sendMessage(net.minecraft.text.Text.literal(msg),false);}
    public LivingEntity getTarget(){return target;}
    public AntiCheat getDetectedAC(){return detectedAC;}
}