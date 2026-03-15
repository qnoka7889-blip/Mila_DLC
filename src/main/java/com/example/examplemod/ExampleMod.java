package com.example.examplemod;

import net.fabricmc.api.ClientModInitializer;

public class ExampleMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Client.startup();
    }
}