package com.example.examplemod.Module.imlp;

import com.example.examplemod.Client;
import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;

public class Hitboxes extends Module {

    private final Setting<Double>  size    = new Setting<>("Size",    0.5, 0.0, 3.0);
    private final Setting<Double>  sizeY   = new Setting<>("SizeY",   0.0, 0.0, 3.0);
    private final Setting<Boolean> players = new Setting<>("Players", true);
    private final Setting<Boolean> mobs    = new Setting<>("Mobs",    true);

    private static boolean registered = false;

    public Hitboxes() {
        super("Hitboxes", GLFW.GLFW_KEY_UNKNOWN, Category.COMBAT);
        SettingManager.register(this, size, sizeY, players, mobs);

        if (!registered) {
            registered = true;
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                for (Module m : Client.modules) {
                    if (m instanceof Hitboxes h && h.isToggled()) {
                        h.expandBoxes(client);
                    }
                }
            });
        }
    }

    private void expandBoxes(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) return;

        double s = size.getValue();

        for (Entity ent : mc.world.getEntities()) {
            if (ent == mc.player) continue;
            if (!(ent instanceof LivingEntity)) continue;
            if (ent instanceof PlayerEntity && !players.getValue()) continue;
            if (!(ent instanceof PlayerEntity) && !mobs.getValue()) continue;

            double cx = ent.getX();
            double cy = ent.getY();
            double cz = ent.getZ();
            double h  = ent.getHeight() + sizeY.getValue();

            // Всегда расширяем хитбокс
            ent.setBoundingBox(new Box(
                    cx - s, cy - sizeY.getValue() / 2, cz - s,
                    cx + s, cy + h,                    cz + s
            ));

            // Включаем noClip чтобы entity не толкало игрока
            // noClip отключает физическую коллизию с игроком но не отключает hitscan
            ent.noClip = true;
        }
    }

    @Override
    public void onDisable() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null) return;

        for (Entity ent : mc.world.getEntities()) {
            if (!(ent instanceof LivingEntity)) continue;
            ent.noClip = false;
            double cx = ent.getX();
            double cy = ent.getY();
            double cz = ent.getZ();
            float  w  = ent.getWidth() / 2f;
            float  h  = ent.getHeight();
            ent.setBoundingBox(new Box(
                    cx - w, cy,     cz - w,
                    cx + w, cy + h, cz + w
            ));
        }
    }

    @Override public void onEnable()  {}
    @Override public void onUpdate()  {}
}