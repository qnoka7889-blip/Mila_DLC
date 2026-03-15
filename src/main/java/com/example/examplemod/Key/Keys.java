import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class Keys {
    public static void register() {
        // регистрируем клавишу
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.examplemod.toggle",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "category.examplemod"
        ));
    }
}