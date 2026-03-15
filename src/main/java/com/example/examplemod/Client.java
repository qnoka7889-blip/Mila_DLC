package com.example.examplemod;

import com.example.examplemod.Module.Module;
import com.example.examplemod.Module.imlp.AimAssist;
import com.example.examplemod.Module.imlp.AimBot;
import com.example.examplemod.Module.imlp.AutoPearl;
import com.example.examplemod.Module.imlp.ClickGUI;
import com.example.examplemod.Module.imlp.Criticals;
import com.example.examplemod.Module.imlp.ESP;
import com.example.examplemod.Module.imlp.Fullbright;
import com.example.examplemod.Module.imlp.HUD;
import com.example.examplemod.Module.imlp.Hitboxes;
import com.example.examplemod.Module.imlp.KillAura;
import com.example.examplemod.Module.imlp.MiniMap;
import com.example.examplemod.Module.imlp.NoFall;
import com.example.examplemod.Module.imlp.NoRender;
import com.example.examplemod.Module.imlp.Speed;
import com.example.examplemod.Module.imlp.WorldTheme;
import com.example.examplemod.Module.imlp.ServerLagger;


import java.util.ArrayList;
import java.util.List;

public class Client {

    public static final List<Module> modules = new ArrayList<>();

    public static void startup() {
        // Регистрируем модули
        modules.add(new KillAura());
        modules.add(new ClickGUI());
        modules.add(new AimBot());
        modules.add(new AimAssist());
        modules.add(new ESP());
        modules.add(new AutoPearl());
        modules.add(new Criticals());
        modules.add(new NoFall());
        modules.add(new Speed());
        modules.add(new NoRender());
        modules.add(new HUD());
        modules.add(new Fullbright());
        modules.add(new WorldTheme());
        modules.add(new Hitboxes());
        modules.add(new MiniMap());
        modules.add(new ServerLagger());

        // Запускаем обработку клавиш
        KeyHandler.init();

        System.out.println("[SuperClient] Loaded " + modules.size() + " modules");
    }
}