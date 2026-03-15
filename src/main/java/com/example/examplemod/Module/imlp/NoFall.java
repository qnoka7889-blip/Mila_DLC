package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.lwjgl.glfw.GLFW;

public class NoFall extends Module {

    public enum NoFallMode {
        PACKET("Packet"),
        MOTION("Motion");

        final String name;
        NoFallMode(String name) { this.name = name; }
        @Override public String toString() { return name; }
    }

    private final Setting<NoFallMode> modeSetting;

    public NoFall() {
        super("NoFall", GLFW.GLFW_KEY_UNKNOWN, Category.PLAYER);
        modeSetting = new Setting<>("Mode", NoFallMode.PACKET);
        SettingManager.register(this, modeSetting);
    }

    @Override public void onEnable() {}
    @Override public void onDisable() {}

    @Override
    public void onUpdate() {

    }

    @Override
    public void onTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        if (mc.player.isCreative() || mc.player.isSpectator()) return;

        ClientPlayerEntity p = mc.player;

        if (modeSetting.getValue() == NoFallMode.PACKET) {
            // Каждый тик пока падаем — говорим серверу что мы на земле
            if (p.fallDistance > 0 && !p.isOnGround()) {
                mc.getNetworkHandler().sendPacket(
                        new PlayerMoveC2SPacket.PositionAndOnGround(
                                p.getX(), p.getY(), p.getZ(),
                                true,  // onGround
                                false  // horizontalCollision
                        )
                );
                p.fallDistance = 0;
            }
        } else {
            // MOTION — гасим скорость падения
            if (p.fallDistance > 3 && !p.isOnGround()) {
                p.setVelocity(p.getVelocity().x, -0.08, p.getVelocity().z);
                p.fallDistance = 0;
            }
        }
    }
}