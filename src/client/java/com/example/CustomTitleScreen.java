package com.example.examplemod.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public class TitleScreenMixin {

    private static final Identifier BACKGROUND =
            Identifier.of("examplemod", "textures/gui/background.png");

    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void onRenderBackground(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        TitleScreen self = (TitleScreen)(Object)this;
        context.drawTexture(
                RenderLayer::getGuiTextured,
                BACKGROUND,
                0, 0,
                0.0f, 0.0f,
                self.width, self.height,
                self.width, self.height
        );
        ci.cancel();
    }
}