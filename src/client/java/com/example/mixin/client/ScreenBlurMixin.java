package com.example.examplemod.mixin;

import com.example.examplemod.Module.imlp.ClickGUI;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class ScreenBlurMixin {

    @Inject(method = "setScreen", at = @At("TAIL"))
    private void onSetScreen(Screen screen, CallbackInfo ci) {
        if (screen instanceof ClickGUI.ClickGUIScreen) {
            ((MinecraftClient)(Object)this).gameRenderer.clearPostProcessor();
        }
    }
}
```

Это вызовется сразу после открытия экрана и очистит постпроцессор (блюр). Потом:
        ```
Remove-Item -Recurse -Force build
.\gradlew runClient