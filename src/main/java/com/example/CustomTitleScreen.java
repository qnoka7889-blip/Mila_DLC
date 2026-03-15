package com.example;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class CustomTitleScreen extends Screen {

    private static final Identifier BACKGROUND =
            Identifier.of("examplemod", "textures/gui/background.png");

    public CustomTitleScreen() {
        super(Text.empty());
    }

    @Override
    protected void init() {
        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Играть"),
                btn -> this.client.setScreen(new SelectWorldScreen(this))
        ).dimensions(this.width / 2 - 100, this.height / 2, 200, 20).build());

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Выйти"),
                btn -> this.client.scheduleStop()
        ).dimensions(this.width / 2 - 100, this.height / 2 + 25, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.drawTexture(
                RenderLayer::getGuiTextured,
                BACKGROUND,
                0, 0,
                0.0f, 0.0f,
                this.width, this.height,
                this.width, this.height
        );
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}