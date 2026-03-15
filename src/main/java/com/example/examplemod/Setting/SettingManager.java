package com.example.examplemod.Setting;

import com.example.examplemod.Module.Module;

import java.util.*;

public class SettingManager {

    private static final Map<Module, List<Setting<?>>> settings = new LinkedHashMap<>();

    public static void register(Module module, Setting<?>... s) {
        settings.computeIfAbsent(module, k -> new ArrayList<>())
                .addAll(Arrays.asList(s));
    }

    public static List<Setting<?>> getSettingsForModule(Module module) {
        return settings.getOrDefault(module, Collections.emptyList());
    }
}