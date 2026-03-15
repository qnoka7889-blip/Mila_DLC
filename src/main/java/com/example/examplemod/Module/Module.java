package com.example.examplemod.Module;

import net.minecraft.client.MinecraftClient;

public abstract class Module {

    protected final MinecraftClient mc = MinecraftClient.getInstance();

    private final String   name;
    private final int      key;
    private final Category category;
    protected boolean        toggled = false;
    private boolean        keyDown = false;

    public Module(String name, int key, Category category) {
        this.name     = name;
        this.key      = key;
        this.category = category;
    }

    public void toggle() {
        toggled = !toggled;
        if (toggled) onEnable();
        else         onDisable();
    }

    public abstract void onUpdate();

    // Вызывается каждый тик пока модуль включён — переопредели в своём модуле
    public void onTick(MinecraftClient mc) {}

    public void onEnable()  {}
    public void onDisable() {}

    public String   getName()     { return name; }
    public int      getKey()      { return key; }
    public Category getCategory() { return category; }
    public boolean  isToggled()   { return toggled; }

    public boolean isKeyDown()            { return keyDown; }
    public void    setKeyDown(boolean kd) { this.keyDown = kd; }


}