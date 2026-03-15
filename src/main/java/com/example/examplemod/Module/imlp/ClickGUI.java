package com.example.examplemod.Module.imlp;

import com.example.examplemod.Client;
import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import javax.script.Invocable;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ClickGUI extends Module {

    public static final List<ClickGUIScreen.ScriptFile> GLOBAL_SCRIPTS = new CopyOnWriteArrayList<>();

    static {
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(50);
                    for (ClickGUIScreen.ScriptFile s : GLOBAL_SCRIPTS) {
                        if (!s.loaded || s.engine == null) continue;
                        try { ((Invocable) s.engine).invokeFunction("onTick"); }
                        catch (NoSuchMethodException ignored) {}
                        catch (Exception e) { System.err.println("[Script][" + s.name + "] " + e.getMessage()); }
                    }
                } catch (InterruptedException e) { break; }
            }
        });
        t.setDaemon(true);
        t.setName("ScriptTickThread");
        t.start();
    }

    public ClickGUI() { super("ClickGUI", GLFW.GLFW_KEY_RIGHT_SHIFT, Category.RENDER); }

    @Override public void onUpdate() {}
    @Override public void onEnable() { mc.setScreen(new ClickGUIScreen()); this.toggle(); }

    // =========================================================================
    public static class ClickGUIScreen extends Screen {

        public static int currentTheme;

        // ── Script helpers ────────────────────────────────────────────────────
        public static class ScriptFile {
            public String name, path;
            public volatile boolean loaded = false;
            public ScriptEngine engine = null;
            public Object classInstance = null;
            public ScriptFile(String name, String path) { this.name = name; this.path = path; }
        }

        private static class BCLoader extends ClassLoader {
            private final Map<String, byte[]> data = new HashMap<>();
            BCLoader(ClassLoader p) { super(p); }
            void add(String n, byte[] b) { data.put(n, b); }
            @Override protected Class<?> findClass(String n) throws ClassNotFoundException {
                byte[] b = data.get(n);
                return b != null ? defineClass(n, b, 0, b.length) : super.findClass(n);
            }
        }

        // =====================================================================
        //  ТЕМА
        // =====================================================================
        public static class Theme {
            public String name;
            public int color1, color2, color3;
            public boolean rainbow, twoTone, threeTone;
            public int bgOn, bgMain, bgSidebar, bgPanel, bgCard;

            Theme(String name, int c1) {
                this.name=name; color1=c1; color2=c1; color3=c1;
                bgOn=blendAlpha(c1,20); bgMain=rgba(10,10,18,240);
                bgSidebar=rgba(15,15,25,255); bgPanel=rgba(18,18,30,255); bgCard=rgba(22,22,36,255);
            }
            Theme(String name, int c1, int c2) { this(name,c1); color2=c2; twoTone=true; bgOn=blendAlpha(c1,20); }
            Theme(String name, int c1, int c2, int c3) { this(name,c1,c2); color3=c3; threeTone=true; }
            static Theme rainbow() { Theme t=new Theme("Rainbow",0xFF5050); t.rainbow=true; return t; }
            static Theme custom(String name) { return new Theme(name, rgba(130,80,255,255), rgba(200,80,255,255), rgba(100,50,200,255)); }

            int accent(float phase) { if (rainbow) return rainbowColor(phase); return color1; }
            int accent2(float phase) { if (rainbow) return rainbowColor((phase+0.33f)%1f); if (twoTone||threeTone) return color2; return color1; }
            int accent3(float phase) { if (rainbow) return rainbowColor((phase+0.66f)%1f); if (threeTone) return color3; return color2; }

            String serialize() {
                return String.join("|", name, hex(color1), hex(color2), hex(color3),
                        String.valueOf(rainbow), String.valueOf(twoTone), String.valueOf(threeTone),
                        hex(bgOn), hex(bgMain), hex(bgSidebar), hex(bgPanel), hex(bgCard));
            }
            static Theme deserialize(String line) {
                try {
                    String[] p=line.split("\\|",-1);
                    if (p.length<12) return null;
                    Theme t=new Theme(p[0], parseHex(p[1]));
                    t.color2=parseHex(p[2]); t.color3=parseHex(p[3]);
                    t.rainbow=Boolean.parseBoolean(p[4]); t.twoTone=Boolean.parseBoolean(p[5]); t.threeTone=Boolean.parseBoolean(p[6]);
                    t.bgOn=parseHex(p[7]); t.bgMain=parseHex(p[8]); t.bgSidebar=parseHex(p[9]); t.bgPanel=parseHex(p[10]); t.bgCard=parseHex(p[11]);
                    return t;
                } catch(Exception e){ return null; }
            }
            static String hex(int c) { return String.format("%08X",c); }
            static int parseHex(String s) { return (int)Long.parseLong(s,16); }
            static int blendAlpha(int c,int a) { return rgba(c>>16&0xFF, c>>8&0xFF, c&0xFF, a); }
        }

        // ── Встроенные темы ───────────────────────────────────────────────────
        private static final List<Theme> BUILTIN_THEMES = new ArrayList<>(Arrays.asList(
                new Theme("Purple",    rgba(130,80,255,255)),
                new Theme("Cyan",      rgba(0,200,220,255)),
                new Theme("Rose",      rgba(255,60,120,255)),
                new Theme("Gold",      rgba(230,180,0,255)),
                new Theme("Lime",      rgba(50,200,80,255)),
                new Theme("Sakura",    rgba(255,150,190,255)),
                new Theme("Mono",      rgba(180,180,200,255)),
                new Theme("Sky",       rgba(60,160,255,255)),
                new Theme("Amber",     rgba(255,140,0,255)),
                new Theme("Teal",      rgba(0,180,160,255)),
                new Theme("Ice",       rgba(150,230,255,255)),
                new Theme("Coral",     rgba(255,100,80,255)),
                new Theme("Dual:Ocean",  rgba(0,160,255,255),   rgba(0,220,160,255)),
                new Theme("Dual:Lava",   rgba(255,80,0,255),    rgba(255,200,0,255)),
                new Theme("Dual:Neon",   rgba(255,0,200,255),   rgba(0,255,200,255)),
                new Theme("Dual:Candy",  rgba(255,80,180,255),  rgba(80,200,255,255)),
                new Theme("Dual:Dusk",   rgba(180,80,255,255),  rgba(255,120,60,255)),
                new Theme("Dual:Storm",  rgba(60,80,255,255),   rgba(140,0,255,255)),
                new Theme("Dual:Poison", rgba(100,255,60,255),  rgba(200,255,0,255)),
                new Theme("Dual:Blood",  rgba(200,0,50,255),    rgba(255,80,0,255)),
                new Theme("Tri:Aurora",  rgba(80,255,180,255),  rgba(80,100,255,255),  rgba(255,80,180,255)),
                new Theme("Tri:Fire",    rgba(255,220,0,255),   rgba(255,120,0,255),   rgba(200,30,0,255)),
                new Theme("Tri:Night",   rgba(60,60,255,255),   rgba(120,0,255,255),   rgba(200,0,120,255)),
                new Theme("Tri:Forest",  rgba(80,220,80,255),   rgba(160,255,60,255),  rgba(40,160,80,255)),
                new Theme("Tri:Arctic",  rgba(150,230,255,255), rgba(80,180,255,255),  rgba(140,80,255,255)),
                new Theme("Tri:Galaxy",  rgba(180,60,255,255),  rgba(60,160,255,255),  rgba(255,60,180,255)),
                Theme.rainbow()
        ));

        private static final List<Theme> CUSTOM_THEMES = new ArrayList<>();
        public static int currentThemeIdx = 0;

        static Theme activeTheme() {
            List<Theme> all = allThemes();
            return all.get(Math.max(0, Math.min(currentThemeIdx, all.size()-1)));
        }
        private static List<Theme> allThemes() {
            List<Theme> all = new ArrayList<>(BUILTIN_THEMES);
            all.addAll(CUSTOM_THEMES);
            return all;
        }

        // =====================================================================
        //  КОНФИГ ТЕМ
        // =====================================================================
        private static File configFile;
        private static boolean configLoaded = false;

        private static void loadConfig() {
            if (configLoaded) return;
            configLoaded = true;
            try {
                configFile = new File(System.getProperty("user.dir"), "run/config/clickgui.cfg");
                configFile.getParentFile().mkdirs();
                if (!configFile.exists()) { saveConfig(); return; }
                List<String> lines = Files.readAllLines(configFile.toPath());
                String section = "";
                for (String line : lines) {
                    line = line.trim();
                    if (line.startsWith("[") && line.endsWith("]")) { section=line.substring(1,line.length()-1); continue; }
                    if (section.equals("theme") && line.startsWith("index=")) {
                        try { currentThemeIdx = Integer.parseInt(line.substring(6)); } catch(Exception ignored){}
                    }
                    if (section.equals("custom")) {
                        Theme t = Theme.deserialize(line);
                        if (t != null) CUSTOM_THEMES.add(t);
                    }
                }
            } catch(Exception e) { System.err.println("[ClickGUI] Config load error: "+e.getMessage()); }
        }

        public static void saveConfig() {
            try {
                if (configFile == null) {
                    configFile = new File(System.getProperty("user.dir"), "run/config/clickgui.cfg");
                    configFile.getParentFile().mkdirs();
                }
                StringBuilder sb = new StringBuilder();
                sb.append("[theme]\nindex=").append(currentThemeIdx).append("\n\n[custom]\n");
                for (Theme t : CUSTOM_THEMES) sb.append(t.serialize()).append("\n");
                Files.write(configFile.toPath(), sb.toString().getBytes());
            } catch(Exception e) { System.err.println("[ClickGUI] Config save error: "+e.getMessage()); }
        }

        // =====================================================================
        //  КОНФИГИ МОДУЛЕЙ (.no4ka)
        // =====================================================================
        private static File getModConfigDir() {
            File dir = new File(System.getProperty("user.dir"), "run/configs");
            dir.mkdirs();
            return dir;
        }

        private static List<String> listModConfigs() {
            List<String> names = new ArrayList<>();
            File[] files = getModConfigDir().listFiles(f -> f.getName().endsWith(".no4ka"));
            if (files != null) {
                Arrays.sort(files);
                for (File f : files) names.add(f.getName().replace(".no4ka", ""));
            }
            return names;
        }

        @SuppressWarnings("unchecked")
        private boolean saveModConfig(String name) {
            try {
                File file = new File(getModConfigDir(), name + ".no4ka");
                StringBuilder sb = new StringBuilder();
                sb.append("# Mila config: ").append(name).append("\n");
                for (Module m : Client.modules) {
                    sb.append("module=").append(m.getName()).append(";enabled=").append(m.isToggled());
                    for (Setting<?> s : SettingManager.getSettingsForModule(m)) {
                        sb.append(";").append(s.getName()).append("=").append(s.getValue());
                    }
                    sb.append("\n");
                }
                Files.write(file.toPath(), sb.toString().getBytes());
                return true;
            } catch (Exception e) { System.err.println("[ModConfig] Save error: "+e.getMessage()); return false; }
        }

        @SuppressWarnings("unchecked")
        private boolean loadModConfig(String name) {
            try {
                File file = new File(getModConfigDir(), name + ".no4ka");
                if (!file.exists()) return false;
                for (String line : Files.readAllLines(file.toPath())) {
                    line = line.trim();
                    if (line.startsWith("#") || line.isEmpty()) continue;
                    String[] parts = line.split(";");
                    if (parts.length == 0 || !parts[0].startsWith("module=")) continue;
                    String modName = parts[0].substring(7).trim();
                    Module target = null;
                    for (Module m : Client.modules) if (m.getName().equalsIgnoreCase(modName)) { target=m; break; }
                    if (target == null) continue;
                    Map<String,String> kv = new HashMap<>();
                    for (int i=1;i<parts.length;i++) { int eq=parts[i].indexOf('='); if(eq>0) kv.put(parts[i].substring(0,eq).trim(), parts[i].substring(eq+1).trim()); }
                    boolean en = Boolean.parseBoolean(kv.getOrDefault("enabled","false"));
                    if (en && !target.isToggled()) target.toggle();
                    else if (!en && target.isToggled()) target.toggle();
                    for (Setting<?> s : SettingManager.getSettingsForModule(target)) {
                        String val = kv.get(s.getName());
                        if (val == null) continue;
                        try {
                            if (s.getValue() instanceof Boolean) ((Setting<Boolean>)s).setValue(Boolean.parseBoolean(val));
                            else if (s.getValue() instanceof Integer) ((Setting<Integer>)s).setValue(Integer.parseInt(val));
                            else if (s.getValue() instanceof Double) ((Setting<Double>)s).setValue(Double.parseDouble(val));
                            else if (s.getValue() instanceof Float) ((Setting<Float>)s).setValue(Float.parseFloat(val));
                            else if (s.getValue() instanceof String) ((Setting<String>)s).setValue(val);
                        } catch (Exception ignored) {}
                    }
                }
                return true;
            } catch (Exception e) { System.err.println("[ModConfig] Load error: "+e.getMessage()); return false; }
        }

        private boolean deleteModConfig(String name) {
            File file = new File(getModConfigDir(), name + ".no4ka");
            return file.exists() && file.delete();
        }

        // =====================================================================
        //  Rainbow
        // =====================================================================
        public static final int RAINBOW_PHASE_MS = 3000;
        public static int rainbowColor(float phase) {
            float hue = ((System.currentTimeMillis() % RAINBOW_PHASE_MS) / (float)RAINBOW_PHASE_MS + phase) % 1f;
            java.awt.Color c = java.awt.Color.getHSBColor(hue, 0.85f, 1f);
            return rgba(c.getRed(), c.getGreen(), c.getBlue(), 255);
        }

        // ── Цвета UI ──────────────────────────────────────────────────────────
        private static final int COL_TEXT        = rgba(220,220,235,255);
        private static final int COL_TEXT_DIM    = rgba(130,130,155,255);
        private static final int COL_DIVIDER     = rgba(40,40,65,255);
        private static final int COL_SEARCH_BG   = rgba(25,25,40,255);
        private static final int COL_SETTINGS_BG = rgba(14,14,24,250);
        private static final int COL_CARD_HOV    = rgba(28,28,46,255);
        private static final int COL_GREEN       = rgba(50,200,80,255);
        private static final int COL_RED         = rgba(200,60,60,255);
        private static final int COL_BLUE        = rgba(60,160,255,255);

        // ── Размеры ───────────────────────────────────────────────────────────
        private static final int SIDEBAR_W   = 134;
        private static final int HEADER_H    = 50;
        private static final int CAT_H       = 36;
        private static final int CARD_W      = 110;
        private static final int CARD_H      = 46;
        private static final int CARD_PAD    = 6;
        private static final int CONTENT_PAD = 10;
        private static final int TPANEL_W    = 280;
        private static final int TPANEL_HDR  = 22;
        private static final int TDOT        = 16;
        private static final int TDOT_SP     = 4;
        private static final int TCOLS       = 6;

        // ── Состояния ─────────────────────────────────────────────────────────
        private boolean    themeOpen       = false;
        private boolean    showThemeBuilder = false;
        private boolean    showScripts     = false;
        private boolean    showConfigs     = false;   // ← НОВОЕ

        // Theme builder
        private Theme  editTheme    = null;
        private String editName     = "MyTheme";
        private boolean editNameFocus = false;
        private int    editChannel  = 0;
        private float  editH=0.76f, editS=0.69f, editV=1f;
        private int    editType     = 0;
        private static final String[] EDIT_TYPE_NAMES = {"1-Color","2-Color","3-Color"};
        private int    dragSlider   = -1;

        // Module configs
        private List<String> modConfigList  = new ArrayList<>();
        private String       cfgNewName     = "myconfig";
        private boolean      cfgNameFocus   = false;
        // Состояние подтверждения удаления
        private String       cfgDeleteConfirm = null;

        // Остальные
        private Category   selectedCat = Category.COMBAT;
        private String     searchQuery = "";
        private boolean    searchFocus = false;
        private Module     selMod      = null;
        private int        setX=0, setY=0;
        private Setting<?> dragS       = null;
        private boolean    dragSl      = false;
        private final List<ScriptFile> scripts    = GLOBAL_SCRIPTS;
        private final List<ScriptFile> clsScripts = new ArrayList<>();
        private File luaDir, clsDir;

        public ClickGUIScreen() {
            super(Text.literal("ClickGUI"));
            loadConfig();
            initFolders();
            reload();
            modConfigList = listModConfigs();
        }

        @Override protected void init() {}
        @Override public boolean shouldPause() { return false; }

        private void initFolders() {
            File run = new File(System.getProperty("user.dir"), "run/scripts");
            luaDir = new File(run, "lua"); clsDir = new File(run, "class");
            run.mkdirs(); luaDir.mkdirs(); clsDir.mkdirs();
        }

        private void reload() {
            if (luaDir.exists()) {
                File[] ff = luaDir.listFiles(f -> f.getName().endsWith(".lua") || f.getName().endsWith(".js"));
                if (ff != null) for (File f : ff) {
                    String nm = f.getName().replaceAll("\\.(lua|js)$","");
                    if (scripts.stream().noneMatch(s -> s.name.equals(nm)))
                        scripts.add(new ScriptFile(nm, f.getAbsolutePath()));
                }
            }
            clsScripts.clear();
            if (clsDir.exists()) {
                File[] ff = clsDir.listFiles(f -> f.getName().endsWith(".class") && !f.getName().contains("$"));
                if (ff != null) for (File f : ff)
                    clsScripts.add(new ScriptFile(f.getName().replace(".class",""), f.getAbsolutePath()));
            }
        }

        // ── Хелперы темы ──────────────────────────────────────────────────────
        private Theme theme()  { return activeTheme(); }
        private float ph()     { return (System.currentTimeMillis() % RAINBOW_PHASE_MS) / (float)RAINBOW_PHASE_MS; }
        private int accent()   { return theme().accent(ph()); }
        private int accent2()  { return theme().accent2(ph()); }
        private int accent3()  { return theme().accent3(ph()); }
        private int bgOn()     { return theme().bgOn; }
        private int bgMain()   { return theme().bgMain; }
        private int bgSidebar(){ return theme().bgSidebar; }
        private int bgPanel()  { return theme().bgPanel; }
        private int bgCard()   { return theme().bgCard; }

        // =====================================================================
        //  RENDER
        // =====================================================================
        @Override
        public void render(DrawContext ctx, int mx, int my, float delta) {
            int ww = Math.min(width-40,780), wh = Math.min(height-40,480);
            int wx = (width-ww)/2, wy = (height-wh)/2;

            drawShadow(ctx, wx, wy, ww, wh, 10);
            ctx.fill(wx, wy, wx+ww, wy+wh, bgMain());

            renderSidebar(ctx, wx, wy, wh, mx, my);
            renderHeader(ctx, wx+SIDEBAR_W, wy, ww-SIDEBAR_W, HEADER_H, mx, my);

            if      (showScripts)      renderScripts(ctx, wx+SIDEBAR_W, wy+HEADER_H, ww-SIDEBAR_W, wh-HEADER_H, mx, my);
            else if (showThemeBuilder) renderThemeBuilder(ctx, wx+SIDEBAR_W, wy+HEADER_H, ww-SIDEBAR_W, wh-HEADER_H, mx, my);
            else if (showConfigs)      renderConfigs(ctx, wx+SIDEBAR_W, wy+HEADER_H, ww-SIDEBAR_W, wh-HEADER_H, mx, my);
            else                       renderModules(ctx, wx+SIDEBAR_W, wy+HEADER_H, ww-SIDEBAR_W, wh-HEADER_H, mx, my);

            renderThemePanel(ctx, wx, wy, ww, wh, mx, my);
            if (selMod != null) renderSettings(ctx, mx, my);
            super.render(ctx, mx, my, delta);
        }

        // =====================================================================
        //  ВКЛАДКА КОНФИГОВ
        // =====================================================================
        private void renderConfigs(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
            ctx.fill(x, y, x+w, y+h, bgPanel());

            int cx = x + CONTENT_PAD;
            int cy = y + CONTENT_PAD;

            // ── Заголовок ────────────────────────────────────────────────────
            drawText(ctx, "💾 Module Configs", cx, cy, accent());
            drawText(ctx, "  формат: .no4ka", cx + 110, cy, COL_TEXT_DIM);
            cy += 14;
            ctx.fill(cx, cy, cx+w-CONTENT_PAD*2, cy+1, COL_DIVIDER);
            cy += 8;

            // ── Строка сохранения ─────────────────────────────────────────────
            drawText(ctx, "Имя:", cx, cy+4, COL_TEXT_DIM);
            int nbx=cx+36, nbw=200, nbh=18;
            // рамка подсветка
            ctx.fill(nbx-1, cy-1, nbx+nbw+1, cy+nbh+1, cfgNameFocus ? accent() : COL_DIVIDER);
            ctx.fill(nbx, cy, nbx+nbw, cy+nbh, rgba(18,18,32,255));
            drawText(ctx, cfgNewName + (cfgNameFocus ? "▌" : ""), nbx+4, cy+5, COL_TEXT);

            // Кнопка Save
            int sbx=nbx+nbw+6, sbw=72, sbh=18;
            boolean shov = mx>=sbx&&mx<=sbx+sbw&&my>=cy&&my<=cy+sbh;
            ctx.fill(sbx, cy, sbx+sbw, cy+sbh, shov ? rgba(50,200,80,60) : rgba(20,20,38,255));
            ctx.fill(sbx, cy, sbx+sbw, cy+1, COL_GREEN);
            ctx.fill(sbx, cy, sbx+1, cy+sbh, COL_GREEN);
            drawCenteredText(ctx, "💾 Сохранить", sbx+sbw/2, cy+5, COL_GREEN);
            cy += 26;

            // ── Список конфигов ───────────────────────────────────────────────
            ctx.fill(cx, cy, cx+w-CONTENT_PAD*2, cy+1, COL_DIVIDER);
            cy += 6;

            if (modConfigList.isEmpty()) {
                drawText(ctx, "§7Нет сохранённых конфигов. Введи имя и нажми «Сохранить».", cx+4, cy+4, COL_TEXT_DIM);
            } else {
                for (int i = 0; i < modConfigList.size(); i++) {
                    String cfgName = modConfigList.get(i);
                    int ry = cy + i * 26;
                    boolean rowHov = mx>=cx && mx<=cx+w-CONTENT_PAD*2 && my>=ry && my<=ry+22;

                    // Фон строки
                    ctx.fill(cx, ry, cx+w-CONTENT_PAD*2, ry+22,
                            rowHov ? rgba(28,28,48,255) : rgba(20,20,36,255));
                    // Боковая полоска
                    ctx.fill(cx, ry, cx+3, ry+22, COL_GREEN);

                    // Иконка + имя файла
                    drawText(ctx, "📄", cx+6, ry+7, COL_GREEN);
                    drawText(ctx, cfgName, cx+22, ry+7, COL_TEXT);
                    drawText(ctx, ".no4ka", cx+22+client.textRenderer.getWidth(cfgName)+2, ry+7, COL_TEXT_DIM);

                    // Кнопка LOAD
                    int lbw=58, lbh=16, lbx=cx+w-CONTENT_PAD*2-lbw*2-10, lby=ry+3;
                    boolean lhov = mx>=lbx&&mx<=lbx+lbw&&my>=lby&&my<=lby+lbh;
                    ctx.fill(lbx, lby, lbx+lbw, lby+lbh, lhov ? rgba(60,160,255,50) : rgba(20,20,40,255));
                    ctx.fill(lbx, lby, lbx+lbw, lby+1, COL_BLUE);
                    ctx.fill(lbx, lby, lbx+1, lby+lbh, COL_BLUE);
                    drawCenteredText(ctx, "▶ Load", lbx+lbw/2, lby+4, COL_BLUE);

                    // Кнопка DELETE (с подтверждением)
                    int dbw=58, dbh=16, dbx=cx+w-CONTENT_PAD*2-dbw-4, dby=ry+3;
                    boolean isConfirm = cfgName.equals(cfgDeleteConfirm);
                    boolean dhov = mx>=dbx&&mx<=dbx+dbw&&my>=dby&&my<=dby+dbh;
                    int delCol = isConfirm ? rgba(255,80,40,255) : COL_RED;
                    ctx.fill(dbx, dby, dbx+dbw, dby+dbh, dhov ? rgba(r(delCol),g(delCol),b(delCol),60) : rgba(20,20,40,255));
                    ctx.fill(dbx, dby, dbx+dbw, dby+1, delCol);
                    ctx.fill(dbx, dby, dbx+1, dby+dbh, delCol);
                    drawCenteredText(ctx, isConfirm ? "⚠ Точно?" : "✗ Удалить", dbx+dbw/2, dby+4, delCol);
                }
            }

            // ── Подсказка снизу ───────────────────────────────────────────────
            int helpY = y + h - 16;
            ctx.fill(x, helpY-2, x+w, helpY-1, COL_DIVIDER);
            drawText(ctx, "Конфиги сохраняются в: run/configs/*.no4ka", cx, helpY, COL_TEXT_DIM);
        }

        // =====================================================================
        //  ПАНЕЛЬ ТЕМ
        // =====================================================================
        private void renderThemePanel(DrawContext ctx, int wx, int wy, int ww, int wh, int mx, int my) {
            List<Theme> all = allThemes();
            int rows  = (int)Math.ceil((double)all.size() / TCOLS);
            int pW    = TPANEL_W;
            int pHFull= TPANEL_HDR + rows*(TDOT+TDOT_SP) + 10 + 16;
            int pHCol = TPANEL_HDR;
            int pH    = themeOpen ? pHFull : pHCol;
            int px    = wx + ww - pW - CONTENT_PAD;
            int py    = wy + wh - pH - CONTENT_PAD;

            drawShadow(ctx, px, py, pW, pH, 5);
            ctx.fill(px, py, px+pW, py+pH, rgba(10,10,20,235));
            ctx.fill(px, py, px+pW, py+2, accent());
            ctx.fill(px, py, px+2, py+pH, accent());
            int aR=r(accent()), aG=g(accent()), aB=b(accent());
            ctx.fill(px, py, px+pW, py+TPANEL_HDR, rgba(aR,aG,aB,20));
            drawText(ctx, "✦ Themes — " + theme().name, px+8, py+7, accent());
            drawText(ctx, themeOpen ? "▲" : "▼", px+pW-14, py+7, accent2());
            if (!themeOpen) return;

            int startX=px+8, startY=py+TPANEL_HDR+4;
            renderThemeDots(ctx, all, startX, startY, mx, my);

            int btnY=py+TPANEL_HDR+rows*(TDOT+TDOT_SP)+8;
            boolean hovN=mx>=px+8&&mx<=px+88&&my>=btnY&&my<=btnY+14;
            ctx.fill(px+8, btnY, px+88, btnY+14, hovN?rgba(aR,aG,aB,60):rgba(30,30,50,255));
            ctx.fill(px+8, btnY, px+88, btnY+1, accent());
            drawCenteredText(ctx, "+ New Theme", px+48, btnY+3, accent());
            boolean hovB=mx>=px+100&&mx<=px+180&&my>=btnY&&my<=btnY+14;
            ctx.fill(px+100, btnY, px+180, btnY+14, showThemeBuilder?accent():(hovB?rgba(aR,aG,aB,100):rgba(30,30,50,255)));
            ctx.fill(px+100, btnY, px+180, btnY+1, accent2());
            drawCenteredText(ctx, "⚙ Builder", px+140, btnY+3, accent2());
            boolean hovS=mx>=px+192&&mx<=px+272&&my>=btnY&&my<=btnY+14;
            ctx.fill(px+192, btnY, px+272, btnY+14, hovS?rgba(50,200,80,40):rgba(30,30,50,255));
            ctx.fill(px+192, btnY, px+272, btnY+1, COL_GREEN);
            drawCenteredText(ctx, "💾 Save", px+232, btnY+3, COL_GREEN);
        }

        private void renderThemeDots(DrawContext ctx, List<Theme> all, int startX, int startY, int mx, int my) {
            for (int i=0; i<all.size(); i++) {
                Theme t=all.get(i);
                int col=i%TCOLS, row=i/TCOLS;
                int dx=startX+col*(TDOT+TDOT_SP), dy=startY+row*(TDOT+TDOT_SP);
                boolean sel=(i==currentThemeIdx), hov=mx>=dx&&mx<=dx+TDOT&&my>=dy&&my<=dy+TDOT;
                if (t.rainbow) drawRainbowDot(ctx, dx, dy, TDOT);
                else if (t.threeTone) { ctx.fill(dx,dy,dx+TDOT,dy+TDOT,t.color1); fillTriangle(ctx,dx,dy,TDOT,t.color2,1); fillTriangle(ctx,dx,dy,TDOT,t.color3,2); }
                else if (t.twoTone) { ctx.fill(dx,dy,dx+TDOT/2,dy+TDOT,t.color1); ctx.fill(dx+TDOT/2,dy,dx+TDOT,dy+TDOT,t.color2); }
                else ctx.fill(dx,dy,dx+TDOT,dy+TDOT,t.color1);
                if (sel) { ctx.fill(dx-2,dy-2,dx+TDOT+2,dy+TDOT+2,rgba(255,255,255,70)); drawText(ctx,"✓",dx+TDOT/2-3,dy+TDOT/2-4,0xFFFFFFFF); }
                else if (hov) ctx.fill(dx-1,dy-1,dx+TDOT+1,dy+TDOT+1,rgba(255,255,255,40));
                if (hov) { int tw=client.textRenderer.getWidth(t.name)+6; ctx.fill(dx,dy-14,dx+tw,dy-2,rgba(10,10,20,220)); drawText(ctx,t.name,dx+3,dy-12,COL_TEXT); }
            }
        }

        private void fillTriangle(DrawContext ctx, int x, int y, int size, int color, int part) {
            if (part==1) { for (int row=size/2;row<size;row++) { int s=(row-size/2)*size/(size/2); ctx.fill(x+s,y+row,x+size,y+row+1,color); } }
            else ctx.fill(x+size*2/3,y,x+size,y+size/2,color);
        }

        // =====================================================================
        //  КОНСТРУКТОР ТЕМ
        // =====================================================================
        private void renderThemeBuilder(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
            ctx.fill(x, y, x+w, y+h, bgPanel());
            if (editTheme==null) editTheme=Theme.custom("MyTheme");
            int cx=x+10, cy=y+10;
            drawText(ctx,"✦ Theme Builder",cx,cy,accent()); cy+=14;
            ctx.fill(cx,cy,cx+w-20,cy+1,COL_DIVIDER); cy+=6;
            drawText(ctx,"Type:",cx,cy+3,COL_TEXT_DIM);
            for (int i=0;i<3;i++) {
                int bx=cx+40+i*64, bw=58, bh=14; boolean sel=editType==i, hov=mx>=bx&&mx<=bx+bw&&my>=cy&&my<=cy+bh;
                ctx.fill(bx,cy,bx+bw,cy+bh,sel?rgba(r(accent()),g(accent()),b(accent()),180):(hov?rgba(40,40,60,255):rgba(25,25,40,255)));
                ctx.fill(bx,cy,bx+bw,cy+1,sel?accent():COL_DIVIDER);
                drawCenteredText(ctx,EDIT_TYPE_NAMES[i],bx+bw/2,cy+3,sel?0xFFFFFFFF:COL_TEXT_DIM);
            }
            cy+=20;
            drawText(ctx,"Name:",cx,cy+3,COL_TEXT_DIM);
            int nbx=cx+40,nbw=160,nbh=14;
            ctx.fill(nbx,cy,nbx+nbw,cy+nbh,rgba(20,20,35,255));
            ctx.fill(nbx,cy,nbx+nbw,cy+1,editNameFocus?accent():COL_DIVIDER);
            drawText(ctx,editName+(editNameFocus?"▌":""),nbx+4,cy+3,COL_TEXT);
            cy+=20;
            int channelCount=editType==0?1:editType==1?2:3;
            String[] channelLabels={"Primary","Secondary","Tertiary"};
            for (int i=0;i<channelCount;i++) {
                int bx=cx+i*68,bw=62,bh=14; boolean sel=editChannel==i,hov=mx>=bx&&mx<=bx+bw&&my>=cy&&my<=cy+bh;
                int cc=i==0?editTheme.color1:i==1?editTheme.color2:editTheme.color3;
                ctx.fill(bx,cy,bx+bw,cy+bh,sel?cc:rgba(25,25,40,255));
                ctx.fill(bx,cy,bx+bw,cy+1,sel?0xFFFFFFFF:cc);
                drawCenteredText(ctx,channelLabels[i],bx+bw/2,cy+3,sel?0xFFFFFFFF:COL_TEXT_DIM);
            }
            cy+=20;
            renderHSVSlider(ctx,cx,cy,w-20,0,editH,mx,my,"H"); cy+=20;
            renderHSVSlider(ctx,cx,cy,w-20,1,editS,mx,my,"S"); cy+=20;
            renderHSVSlider(ctx,cx,cy,w-20,2,editV,mx,my,"V"); cy+=20;
            int curColor=hsvToRgb(editH,editS,editV);
            ctx.fill(cx,cy,cx+40,cy+20,curColor); drawText(ctx,"→ "+String.format("#%06X",curColor&0xFFFFFF),cx+46,cy+6,COL_TEXT); cy+=28;
            drawText(ctx,"Preview:",cx,cy,accent()); cy+=12;
            renderThemePreview(ctx,cx,cy,w-20,60,editTheme); cy+=68;
            renderBuilderButton(ctx,cx,cy,90,16,"➕ Add Theme",COL_GREEN,mx,my);
            renderBuilderButton(ctx,cx+96,cy,90,16,"💾 Save Config",rgba(230,180,0,255),mx,my);
            renderBuilderButton(ctx,cx+192,cy,90,16,"✗ Delete All Custom",COL_RED,mx,my);
        }

        private void renderHSVSlider(DrawContext ctx, int x, int y, int w, int channel, float val, int mx, int my, String label) {
            int sw=w-60, sh=8, sx=x+30, sy=y+3;
            drawText(ctx,label,x,y+1,COL_TEXT_DIM);
            if (channel==0) { for (int i=0;i<sw;i++) { java.awt.Color c=java.awt.Color.getHSBColor((float)i/sw,1f,1f); ctx.fill(sx+i,sy,sx+i+1,sy+sh,rgba(c.getRed(),c.getGreen(),c.getBlue(),255)); } }
            else if (channel==1) { java.awt.Color cv=java.awt.Color.getHSBColor(editH,1f,editV); for (int i=0;i<sw;i++) { float t=(float)i/sw; ctx.fill(sx+i,sy,sx+i+1,sy+sh,rgba((int)(128*(1-t)+cv.getRed()*t),(int)(128*(1-t)+cv.getGreen()*t),(int)(128*(1-t)+cv.getBlue()*t),255)); } }
            else { java.awt.Color cv=java.awt.Color.getHSBColor(editH,editS,1f); for (int i=0;i<sw;i++) { float t=(float)i/sw; ctx.fill(sx+i,sy,sx+i+1,sy+sh,rgba((int)(cv.getRed()*t),(int)(cv.getGreen()*t),(int)(cv.getBlue()*t),255)); } }
            int hx=sx+(int)(val*sw);
            ctx.fill(hx-2,sy-3,hx+2,sy+sh+3,0xFFFFFFFF);
            drawText(ctx,String.format("%.2f",val),sx+sw+6,y+1,COL_TEXT_DIM);
        }

        private void renderThemePreview(DrawContext ctx, int x, int y, int w, int h, Theme t) {
            int tw=t!=null?t.accent(ph()):accent(), tw2=t!=null?t.accent2(ph()):accent2();
            ctx.fill(x,y,x+w,y+h,rgba(22,22,36,255));
            ctx.fill(x,y,x+3,y+h,tw); ctx.fill(x,y,x+w,y+2,tw);
            ctx.fill(x+3,y,x+w,y+h,rgba(r(tw),g(tw),b(tw),15));
            drawText(ctx,"● ModuleName",x+10,y+8,tw);
            ctx.fill(x+10,y+22,x+w-20,y+26,rgba(40,40,60,255));
            ctx.fill(x+10,y+22,x+10+(int)(100*editV),y+26,tw2);
            drawText(ctx,"Setting",x+10,y+32,COL_TEXT_DIM);
            drawText(ctx,t!=null?t.name:"Preview",x+10,y+h-14,tw2);
        }

        private void renderBuilderButton(DrawContext ctx, int x, int y, int w, int h, String label, int col, int mx, int my) {
            boolean hov=mx>=x&&mx<=x+w&&my>=y&&my<=y+h;
            ctx.fill(x,y,x+w,y+h,hov?rgba(r(col),g(col),b(col),60):rgba(20,20,35,255));
            ctx.fill(x,y,x+w,y+1,col);
            drawCenteredText(ctx,label,x+w/2,y+4,col);
        }

        // =====================================================================
        //  SIDEBAR
        // =====================================================================
        private void renderSidebar(DrawContext ctx, int wx, int wy, int wh, int mx, int my) {
            ctx.fill(wx,wy,wx+SIDEBAR_W,wy+wh,bgSidebar());
            drawCenteredText(ctx,"✦ Mila DLC",wx+SIDEBAR_W/2,wy+16,accent());
            ctx.fill(wx+10,wy+30,wx+SIDEBAR_W-10,wy+31,COL_DIVIDER);
            int cy=wy+38;
            for (Category cat : Category.values()) {
                boolean sel=selectedCat==cat&&!showScripts&&!showThemeBuilder&&!showConfigs;
                boolean hov=mx>=wx&&mx<=wx+SIDEBAR_W&&my>=cy&&my<=cy+CAT_H;
                if (sel) { ctx.fill(wx,cy,wx+3,cy+CAT_H,accent()); ctx.fill(wx+3,cy,wx+SIDEBAR_W,cy+CAT_H,rgba(r(accent()),g(accent()),b(accent()),28)); }
                else if (hov) ctx.fill(wx,cy,wx+SIDEBAR_W,cy+CAT_H,rgba(255,255,255,8));
                int tc=sel?accent():(hov?COL_TEXT:COL_TEXT_DIM);
                drawText(ctx,getCatIcon(cat),wx+14,cy+(CAT_H-8)/2,tc);
                drawText(ctx,cap(cat.name()),wx+30,cy+(CAT_H-8)/2,tc);
                long cnt=getMods(cat).stream().filter(Module::isToggled).count();
                if (cnt>0) { String badge=String.valueOf(cnt); int bw=textRenderer().getWidth(badge)+6, bx=wx+SIDEBAR_W-bw-6, bby=cy+(CAT_H-12)/2; ctx.fill(bx,bby,bx+bw,bby+12,accent()); drawCenteredText(ctx,badge,bx+bw/2,bby+2,0xFFFFFFFF); }
                cy+=CAT_H;
            }
            ctx.fill(wx+10,cy+4,wx+SIDEBAR_W-10,cy+5,COL_DIVIDER); cy+=14;

            // Scripts
            boolean shov=mx>=wx&&mx<=wx+SIDEBAR_W&&my>=cy&&my<=cy+CAT_H;
            if (showScripts) ctx.fill(wx,cy,wx+3,cy+CAT_H,accent2());
            ctx.fill(wx+(showScripts?3:0),cy,wx+SIDEBAR_W,cy+CAT_H,showScripts?rgba(r(accent2()),g(accent2()),b(accent2()),30):(shov?rgba(255,255,255,8):0));
            int sc=showScripts?accent2():(shov?COL_TEXT:COL_TEXT_DIM);
            drawText(ctx,"⚙",wx+14,cy+(CAT_H-8)/2,sc); drawText(ctx,"Scripts ("+scripts.size()+")",wx+30,cy+(CAT_H-8)/2,sc);
            cy+=CAT_H;

            // Theme Builder
            boolean thov=mx>=wx&&mx<=wx+SIDEBAR_W&&my>=cy&&my<=cy+CAT_H;
            if (showThemeBuilder) ctx.fill(wx,cy,wx+3,cy+CAT_H,accent3());
            ctx.fill(wx+(showThemeBuilder?3:0),cy,wx+SIDEBAR_W,cy+CAT_H,showThemeBuilder?rgba(r(accent3()),g(accent3()),b(accent3()),30):(thov?rgba(255,255,255,8):0));
            int tbc=showThemeBuilder?accent3():(thov?COL_TEXT:COL_TEXT_DIM);
            drawText(ctx,"🎨",wx+14,cy+(CAT_H-8)/2,tbc); drawText(ctx,"Theme Builder",wx+30,cy+(CAT_H-8)/2,tbc);
            cy+=CAT_H;

            // ── Configs ── НОВОЕ ──────────────────────────────────────────────
            boolean cfhov=mx>=wx&&mx<=wx+SIDEBAR_W&&my>=cy&&my<=cy+CAT_H;
            if (showConfigs) ctx.fill(wx,cy,wx+3,cy+CAT_H,COL_GREEN);
            ctx.fill(wx+(showConfigs?3:0),cy,wx+SIDEBAR_W,cy+CAT_H,showConfigs?rgba(50,200,80,30):(cfhov?rgba(255,255,255,8):0));
            int cfc=showConfigs?COL_GREEN:(cfhov?COL_TEXT:COL_TEXT_DIM);
            drawText(ctx,"💾",wx+14,cy+(CAT_H-8)/2,cfc);
            drawText(ctx,"Configs ("+modConfigList.size()+")",wx+30,cy+(CAT_H-8)/2,cfc);

            drawCenteredText(ctx,"v3.0 | 1.21.4",wx+SIDEBAR_W/2,wy+wh-12,rgba(60,60,80,255));
            ctx.fill(wx+SIDEBAR_W,wy,wx+SIDEBAR_W+1,wy+wh,COL_DIVIDER);
        }

        // ── HEADER ───────────────────────────────────────────────────────────
        private void renderHeader(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
            ctx.fill(x,y,x+w,y+h,bgPanel());
            ctx.fill(x,y+h-1,x+w,y+h,COL_DIVIDER);
            String title = showConfigs?"Configs":showThemeBuilder?"Theme Builder":showScripts?"Scripts":cap(selectedCat.name());
            drawText(ctx,title,x+CONTENT_PAD,y+10,COL_TEXT);
            drawText(ctx,"▸ "+theme().name,x+CONTENT_PAD,y+24,accent());
            int sw=150,sh2=20,sx=x+w-sw-CONTENT_PAD,sy=y+(h-sh2)/2;
            ctx.fill(sx-1,sy-1,sx+sw+1,sy+sh2+1,accent());
            ctx.fill(sx,sy,sx+sw,sy+sh2,COL_SEARCH_BG);
            drawText(ctx,(searchFocus?"§f":"")+(searchQuery.isEmpty()?"§7Search...":searchQuery),sx+6,sy+6,COL_TEXT);
            drawText(ctx,"⌕",sx+sw-14,sy+5,COL_TEXT_DIM);
        }

        // ── MODULES ──────────────────────────────────────────────────────────
        private void renderModules(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
            ctx.fill(x,y,x+w,y+h,bgPanel());
            List<Module> mods=getMods(selectedCat);
            if (!searchQuery.isEmpty()) mods=mods.stream().filter(m->m.getName().toLowerCase().contains(searchQuery.toLowerCase())).collect(java.util.stream.Collectors.toList());
            int cols=Math.max(1,(w-CONTENT_PAD)/(CARD_W+CARD_PAD));
            int cx=x+CONTENT_PAD,cy=y+CONTENT_PAD,col=0;
            for (Module m : mods) {
                boolean on=m.isToggled(),hov=mx>=cx&&mx<=cx+CARD_W&&my>=cy&&my<=cy+CARD_H;
                ctx.fill(cx,cy,cx+CARD_W,cy+CARD_H,on?bgOn():(hov?COL_CARD_HOV:bgCard()));
                ctx.fill(cx,cy,cx+CARD_W,cy+1,on?accent():rgba(40,40,65,255));
                ctx.fill(cx,cy,cx+1,cy+CARD_H,on?accent():rgba(40,40,65,255));
                ctx.fill(cx,cy+CARD_H-1,cx+CARD_W,cy+CARD_H,rgba(40,40,65,255));
                ctx.fill(cx+CARD_W-1,cy,cx+CARD_W,cy+CARD_H,rgba(40,40,65,255));
                if (on) { ctx.fill(cx,cy,cx+3,cy+CARD_H,accent()); ctx.fill(cx+3,cy,cx+CARD_W,cy+CARD_H,rgba(r(accent()),g(accent()),b(accent()),12)); }
                drawText(ctx,truncate(m.getName(),CARD_W-10),cx+(on?8:5),cy+8,on?accent():COL_TEXT);
                drawText(ctx,on?"●":"○",cx+CARD_W-12,cy+8,on?accent():COL_TEXT_DIM);
                drawText(ctx,cap(m.getCategory().name()),cx+(on?8:5),cy+CARD_H-14,COL_TEXT_DIM);
                if (hasSettings(m)) { boolean gHov=mx>=cx+CARD_W-14&&mx<=cx+CARD_W-2&&my>=cy+CARD_H-14&&my<=cy+CARD_H-2; drawText(ctx,"⚙",cx+CARD_W-14,cy+CARD_H-13,gHov?accent2():rgba(80,80,100,255)); }
                col++;
                if (col>=cols) { col=0; cx=x+CONTENT_PAD; cy+=CARD_H+CARD_PAD; } else cx+=CARD_W+CARD_PAD;
            }
            if (mods.isEmpty()) drawCenteredText(ctx,"§7No modules found",x+w/2,y+h/2-4,COL_TEXT_DIM);
        }

        // ── SCRIPTS ──────────────────────────────────────────────────────────
        private void renderScripts(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
            ctx.fill(x,y,x+w,y+h,bgPanel());
            ctx.fill(x+CONTENT_PAD,y+CONTENT_PAD,x+CONTENT_PAD+200,y+CONTENT_PAD+20,rgba(20,20,35,255));
            drawText(ctx,"JS/LUA Scripts",x+CONTENT_PAD+6,y+CONTENT_PAD+6,COL_TEXT);
            ctx.fill(x+CONTENT_PAD+210,y+CONTENT_PAD,x+CONTENT_PAD+410,y+CONTENT_PAD+20,rgba(20,20,35,255));
            drawText(ctx,".class Plugins",x+CONTENT_PAD+216,y+CONTENT_PAD+6,COL_TEXT);
            int rbx=x+w-70,rby=y+CONTENT_PAD;
            ctx.fill(rbx,rby,rbx+60,rby+20,rgba(50,40,90,255)); ctx.fill(rbx,rby,rbx+60,rby+1,accent());
            drawCenteredText(ctx,"⟳ Reload",rbx+30,rby+6,accent());
            int sy=y+CONTENT_PAD+26;
            renderScriptList(ctx,x+CONTENT_PAD,sy,200,scripts,mx,my,false);
            renderScriptList(ctx,x+CONTENT_PAD+210,sy,200,clsScripts,mx,my,true);
        }

        private void renderScriptList(DrawContext ctx, int x, int y, int w, List<ScriptFile> list, int mx, int my, boolean cls) {
            if (list.isEmpty()) { drawText(ctx,"§7(empty)",x+4,y+4,COL_TEXT_DIM); return; }
            for (ScriptFile s : list) {
                boolean hov=mx>=x&&mx<=x+w&&my>=y&&my<=y+18;
                ctx.fill(x,y,x+w,y+18,s.loaded?rgba(30,50,30,200):(hov?rgba(30,30,48,200):rgba(22,22,36,200)));
                ctx.fill(x,y,x+2,y+18,s.loaded?rgba(80,200,80,255):rgba(60,60,80,255));
                drawText(ctx,s.loaded?"●":"○",x+5,y+5,s.loaded?rgba(80,200,80,255):COL_TEXT_DIM);
                drawText(ctx,truncate(s.name,w-24),x+18,y+5,s.loaded?rgba(150,255,150,255):COL_TEXT);
                y+=20;
            }
        }

        // ── SETTINGS ─────────────────────────────────────────────────────────
        private void renderSettings(DrawContext ctx, int mx, int my) {
            List<Setting<?>> ss=SettingManager.getSettingsForModule(selMod);
            if (ss.isEmpty()) { selMod=null; return; }
            int sw=190,sh=ss.size()*28+32;
            if (setX==0&&setY==0) { setX=width/2; setY=height/2-sh/2; }
            setX=clamp(setX,5,width-sw-5); setY=clamp(setY,5,height-sh-5);
            drawShadow(ctx,setX,setY,sw,sh,6);
            ctx.fill(setX,setY,setX+sw,setY+sh,COL_SETTINGS_BG);
            ctx.fill(setX,setY,setX+sw,setY+1,accent()); ctx.fill(setX,setY,setX+1,setY+sh,accent());
            ctx.fill(setX+sw-1,setY,setX+sw,setY+sh,COL_DIVIDER); ctx.fill(setX,setY+sh-1,setX+sw,setY+sh,COL_DIVIDER);
            ctx.fill(setX,setY,setX+sw,setY+22,rgba(r(accent()),g(accent()),b(accent()),40));
            drawCenteredText(ctx,selMod.getName(),setX+sw/2,setY+7,accent());
            int sy=setY+26;
            for (Setting<?> s : ss) { renderSetting(ctx,s,setX,sy,sw,mx,my); sy+=28; }
        }

        @SuppressWarnings("unchecked")
        private void renderSetting(DrawContext ctx, Setting<?> s, int x, int y, int w, int mx, int my) {
            boolean hov=mx>=x&&mx<=x+w&&my>=y&&my<=y+26;
            ctx.fill(x,y,x+w,y+26,hov?rgba(28,28,46,255):rgba(22,22,36,200));
            ctx.fill(x,y+25,x+w,y+26,COL_DIVIDER);
            drawText(ctx,s.getName(),x+8,y+9,COL_TEXT);
            if (s.getValue() instanceof Boolean) {
                boolean v=(Boolean)s.getValue(); int bx=x+w-28,by=y+7,bw2=22,bh=12;
                ctx.fill(bx,by,bx+bw2,by+bh,v?rgba(r(accent()),g(accent()),b(accent()),200):rgba(50,50,70,200));
                int cx2=v?bx+bw2-7:bx+1; ctx.fill(cx2,by+1,cx2+10,by+bh-1,v?rgba(220,200,255,255):rgba(120,120,140,255));
            } else if (s.getValue() instanceof Number&&s.hasMinMax()) {
                double min=s.getMinimum(),max=s.getMaximum(),v=((Number)s.getValue()).doubleValue();
                int sx=x+8,slw=w-60,sly=y+18;
                ctx.fill(sx,sly,sx+slw,sly+4,rgba(40,40,60,255));
                int f=(int)(slw*((v-min)/(max-min))); ctx.fill(sx,sly,sx+f,sly+4,accent());
                boolean sh2=mx>=sx+f-5&&mx<=sx+f+5&&my>=sly-4&&my<=sly+8;
                ctx.fill(sx+f-3,sly-3,sx+f+3,sly+7,(sh2||dragS==s)?rgba(200,160,255,255):rgba(160,120,220,255));
                String val=s.getValue() instanceof Integer?String.valueOf(((Number)s.getValue()).intValue()):String.format("%.1f",v);
                drawText(ctx,val,sx+slw+6,y+9,COL_TEXT_DIM);
            } else if (s.getValue() instanceof String) {
                String v=(String)s.getValue(); int bw2=14,rbx=x+w-bw2-6,lbx=rbx-textRenderer().getWidth(v)-bw2-6,by=y+7;
                ctx.fill(lbx,by,lbx+bw2,by+12,rgba(50,40,80,255)); drawCenteredText(ctx,"<",lbx+bw2/2,by+2,accent());
                drawText(ctx,v,lbx+bw2+3,by+2,rgba(220,180,255,255));
                ctx.fill(rbx,by,rbx+bw2,by+12,rgba(50,40,80,255)); drawCenteredText(ctx,">",rbx+bw2/2,by+2,accent());
            }
        }

        // =====================================================================
        //  MOUSE
        // =====================================================================
        @Override
        public boolean mouseClicked(double mx, double my, int btn) {
            int x=(int)mx, y=(int)my;
            if (selMod!=null) {
                List<Setting<?>> ss=SettingManager.getSettingsForModule(selMod);
                int sw=190,sh=ss.size()*28+32;
                if (!(x>=setX&&x<=setX+sw&&y>=setY&&y<=setY+sh)) { selMod=null;setX=setY=0;return true; }
                if (clickSetting(selMod,x,y,btn)) return true;
            }
            int ww=Math.min(width-40,780),wh=Math.min(height-40,480);
            int wx=(width-ww)/2,wy=(height-wh)/2;

            // Панель тем
            if (btn==0) {
                List<Theme> all=allThemes();
                int rows=(int)Math.ceil((double)all.size()/TCOLS);
                int pH=themeOpen?TPANEL_HDR+rows*(TDOT+TDOT_SP)+10+16:TPANEL_HDR;
                int px=wx+ww-TPANEL_W-CONTENT_PAD,py=wy+wh-pH-CONTENT_PAD;
                if (x>=px&&x<=px+TPANEL_W&&y>=py&&y<=py+TPANEL_HDR) { themeOpen=!themeOpen; return true; }
                if (themeOpen) {
                    int startX=px+8,startY=py+TPANEL_HDR+4;
                    for (int i=0;i<all.size();i++) { int col=i%TCOLS,row=i/TCOLS; int dx=startX+col*(TDOT+TDOT_SP),dy=startY+row*(TDOT+TDOT_SP); if (x>=dx&&x<=dx+TDOT&&y>=dy&&y<=dy+TDOT) { currentThemeIdx=i; saveConfig(); return true; } }
                    int btnY=py+TPANEL_HDR+rows*(TDOT+TDOT_SP)+8;
                    if (x>=px+8&&x<=px+88&&y>=btnY&&y<=btnY+14) { editTheme=Theme.custom("Custom"+(CUSTOM_THEMES.size()+1)); editName=editTheme.name; editType=1; showThemeBuilder=true; showScripts=false; showConfigs=false; return true; }
                    if (x>=px+100&&x<=px+180&&y>=btnY&&y<=btnY+14) { showThemeBuilder=!showThemeBuilder; if(showThemeBuilder){showScripts=false;showConfigs=false;} return true; }
                    if (x>=px+192&&x<=px+272&&y>=btnY&&y<=btnY+14) { saveConfig(); chat("§a✓ Config saved!"); return true; }
                }
            }

            // Sidebar
            if (x>=wx&&x<=wx+SIDEBAR_W) {
                int cy=wy+38;
                for (Category cat : Category.values()) {
                    if (y>=cy&&y<=cy+CAT_H&&btn==0) { selectedCat=cat; showScripts=false; showThemeBuilder=false; showConfigs=false; return true; }
                    cy+=CAT_H;
                }
                cy+=14;
                if (y>=cy&&y<=cy+CAT_H&&btn==0) { showScripts=!showScripts; showThemeBuilder=false; showConfigs=false; return true; }
                cy+=CAT_H;
                if (y>=cy&&y<=cy+CAT_H&&btn==0) { showThemeBuilder=!showThemeBuilder; showScripts=false; showConfigs=false; if(editTheme==null)editTheme=Theme.custom("MyTheme"); return true; }
                cy+=CAT_H;
                // Configs кнопка
                if (y>=cy&&y<=cy+CAT_H&&btn==0) {
                    showConfigs=!showConfigs; showScripts=false; showThemeBuilder=false;
                    if (showConfigs) modConfigList=listModConfigs();
                    return true;
                }
            }

            // Search
            int contentX=wx+SIDEBAR_W, sw2=150, sheadY=wy+(HEADER_H-20)/2;
            int sbx=contentX+(ww-SIDEBAR_W)-sw2-CONTENT_PAD;
            if (x>=sbx&&x<=sbx+sw2&&y>=sheadY&&y<=sheadY+20&&btn==0) { searchFocus=!searchFocus; return true; }

            // ── Клики в Configs ────────────────────────────────────────────────
            if (showConfigs && btn==0) {
                int cx=contentX+CONTENT_PAD, cy=wy+HEADER_H+CONTENT_PAD;
                cy+=14+1+8; // заголовок

                // Поле имени
                int nbx=cx+36, nbw=200, nbh=18;
                if (x>=nbx&&x<=nbx+nbw&&y>=cy&&y<=cy+nbh) { cfgNameFocus=true; cfgDeleteConfirm=null; return true; }
                cfgNameFocus=false;

                // Кнопка Save
                int sbx2=nbx+nbw+6, sbw=72, sbh=18;
                if (x>=sbx2&&x<=sbx2+sbw&&y>=cy&&y<=cy+sbh) {
                    if (!cfgNewName.isEmpty()) {
                        if (saveModConfig(cfgNewName)) { modConfigList=listModConfigs(); chat("§a✓ Сохранено: §e"+cfgNewName+".no4ka"); }
                        else chat("§c✗ Ошибка сохранения!");
                    }
                    return true;
                }
                cy+=26+1+6+12; // разделитель + лейбл

                // Список
                int panelW=ww-SIDEBAR_W;
                for (int i=0; i<modConfigList.size(); i++) {
                    String cfgName=modConfigList.get(i);
                    int ry=cy+i*26;

                    // Load
                    int lbw=58,lbh=16,lbx=cx+panelW-CONTENT_PAD*2-lbw*2-10,lby=ry+3;
                    if (x>=lbx&&x<=lbx+lbw&&y>=lby&&y<=lby+lbh) {
                        cfgDeleteConfirm=null;
                        if (loadModConfig(cfgName)) chat("§a✓ Загружено: §e"+cfgName+".no4ka");
                        else chat("§c✗ Ошибка загрузки!");
                        return true;
                    }

                    // Delete (с подтверждением)
                    int dbw=58,dbh=16,dbx=cx+panelW-CONTENT_PAD*2-dbw-4,dby=ry+3;
                    if (x>=dbx&&x<=dbx+dbw&&y>=dby&&y<=dby+dbh) {
                        if (cfgName.equals(cfgDeleteConfirm)) {
                            deleteModConfig(cfgName);
                            modConfigList=listModConfigs();
                            chat("§c✗ Удалено: §e"+cfgName+".no4ka");
                            cfgDeleteConfirm=null;
                        } else {
                            cfgDeleteConfirm=cfgName;
                        }
                        return true;
                    }
                }
                cfgDeleteConfirm=null;
                return true;
            }

            // Theme builder clicks
            if (showThemeBuilder&&btn==0) {
                int bx=contentX+10,byBase=wy+HEADER_H+10+14+6;
                for (int i=0;i<3;i++) { int tbx=bx+40+i*64; if (x>=tbx&&x<=tbx+58&&y>=byBase&&y<=byBase+14) { editType=i; applyEditColor(); return true; } }
                byBase+=20;
                if (x>=bx+40&&x<=bx+200&&y>=byBase&&y<=byBase+14) { editNameFocus=true; return true; }
                editNameFocus=false; byBase+=20;
                int channelCount=editType==0?1:editType==1?2:3;
                for (int i=0;i<channelCount;i++) { int cbx=bx+i*68; if (x>=cbx&&x<=cbx+62&&y>=byBase&&y<=byBase+14) { editChannel=i; loadChannelToHSV(); return true; } }
                byBase+=20;
                int sw3=ww-SIDEBAR_W-20-60,sx3=bx+30;
                for (int ch=0;ch<3;ch++) { if (y>=byBase+ch*20&&y<=byBase+ch*20+10&&x>=sx3&&x<=sx3+sw3) { float v=(float)(x-sx3)/sw3; v=Math.max(0,Math.min(1,v)); if(ch==0)editH=v;else if(ch==1)editS=v;else editV=v; applyEditColor(); dragSlider=ch; return true; } }
                byBase+=60+28;
                if (x>=bx&&x<=bx+90&&y>=byBase&&y<=byBase+16) { if(editTheme!=null){editTheme.name=editName;CUSTOM_THEMES.add(editTheme);currentThemeIdx=BUILTIN_THEMES.size()+CUSTOM_THEMES.size()-1;editTheme=Theme.custom("Custom"+(CUSTOM_THEMES.size()+1));editName=editTheme.name;saveConfig();chat("§a✓ Theme added!");} return true; }
                if (x>=bx+96&&x<=bx+186&&y>=byBase&&y<=byBase+16) { saveConfig(); chat("§a✓ Config saved!"); return true; }
                if (x>=bx+192&&x<=bx+282&&y>=byBase&&y<=byBase+16) { CUSTOM_THEMES.clear(); currentThemeIdx=0; saveConfig(); chat("§c✗ All custom themes deleted."); return true; }
            }

            // Modules / Scripts
            if (!showScripts&&!showThemeBuilder&&!showConfigs) {
                List<Module> mods=getMods(selectedCat);
                if (!searchQuery.isEmpty()) mods=mods.stream().filter(m->m.getName().toLowerCase().contains(searchQuery.toLowerCase())).collect(java.util.stream.Collectors.toList());
                int contentW=ww-SIDEBAR_W,cols=Math.max(1,(contentW-CONTENT_PAD)/(CARD_W+CARD_PAD));
                int cx2=contentX+CONTENT_PAD,cy2=wy+HEADER_H+CONTENT_PAD,col=0;
                for (Module m : mods) {
                    if (x>=cx2&&x<=cx2+CARD_W&&y>=cy2&&y<=cy2+CARD_H) {
                        if (btn==0) { if(hasSettings(m)&&x>=cx2+CARD_W-14&&y>=cy2+CARD_H-14){selMod=m;setX=setY=0;}else m.toggle(); return true; }
                        else if (btn==1&&hasSettings(m)) { selMod=m;setX=setY=0;return true; }
                    }
                    col++; if(col>=cols){col=0;cx2=contentX+CONTENT_PAD;cy2+=CARD_H+CARD_PAD;}else cx2+=CARD_W+CARD_PAD;
                }
            } else if (showScripts) {
                int ww2=ww-SIDEBAR_W,rbx2=contentX+ww2-70,rby2=wy+HEADER_H+CONTENT_PAD;
                if (x>=rbx2&&x<=rbx2+60&&y>=rby2&&y<=rby2+20&&btn==0) { reload();return true; }
                int sy2=wy+HEADER_H+CONTENT_PAD+26;
                for (ScriptFile s : scripts) { if (x>=contentX+CONTENT_PAD&&x<=contentX+CONTENT_PAD+200&&y>=sy2&&y<=sy2+18&&btn==0) { toggleScript(s);return true; } sy2+=20; }
                sy2=wy+HEADER_H+CONTENT_PAD+26; int lx3=contentX+CONTENT_PAD+210;
                for (ScriptFile s : clsScripts) { if (x>=lx3&&x<=lx3+200&&y>=sy2&&y<=sy2+18&&btn==0) { toggleClass(s);return true; } sy2+=20; }
            }
            return super.mouseClicked(mx,my,btn);
        }

        @Override
        public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
            if (dragSl&&dragS!=null&&btn==0) {
                int sw=190; double min=dragS.getMinimum(),max=dragS.getMaximum();
                double pct=Math.max(0,Math.min(1,(mx-setX-8)/(double)(sw-60)));
                double v=min+(max-min)*pct;
                if (dragS.getValue() instanceof Integer) ((Setting<Integer>)dragS).setValue((int)Math.round(v));
                else if (dragS.getValue() instanceof Double) ((Setting<Double>)dragS).setValue(v);
                return true;
            }
            if (dragSlider>=0&&btn==0&&showThemeBuilder) {
                int contentX=(width-Math.min(width-40,780))/2+SIDEBAR_W, bx=contentX+10, sx3=bx+30;
                int sw3=Math.min(width-40,780)-SIDEBAR_W-20-60;
                float v=(float)(mx-sx3)/sw3; v=Math.max(0,Math.min(1,v));
                if(dragSlider==0)editH=v;else if(dragSlider==1)editS=v;else editV=v;
                applyEditColor(); return true;
            }
            return super.mouseDragged(mx,my,btn,dx,dy);
        }

        @Override
        public boolean mouseReleased(double mx, double my, int btn) {
            if (btn==0) { dragSl=false; dragS=null; dragSlider=-1; return false; }
            return super.mouseReleased(mx,my,btn);
        }

        @Override
        public boolean keyPressed(int key, int scan, int mods) {
            if (key==GLFW.GLFW_KEY_ESCAPE) {
                if (selMod!=null) { selMod=null;setX=setY=0;return true; }
                if (searchFocus) { searchFocus=false;searchQuery="";return true; }
                if (editNameFocus) { editNameFocus=false;return true; }
                if (cfgNameFocus) { cfgNameFocus=false;return true; }
                client.setScreen(null); return true;
            }
            if (cfgNameFocus) {
                if (key==GLFW.GLFW_KEY_BACKSPACE&&!cfgNewName.isEmpty()) cfgNewName=cfgNewName.substring(0,cfgNewName.length()-1);
                return true;
            }
            if (editNameFocus) {
                if (key==GLFW.GLFW_KEY_BACKSPACE&&!editName.isEmpty()) editName=editName.substring(0,editName.length()-1);
                return true;
            }
            if (searchFocus) {
                if (key==GLFW.GLFW_KEY_BACKSPACE&&!searchQuery.isEmpty()) searchQuery=searchQuery.substring(0,searchQuery.length()-1);
                return true;
            }
            return super.keyPressed(key,scan,mods);
        }

        @Override
        public boolean charTyped(char c, int mods) {
            if (cfgNameFocus&&c>=32&&c!='/'&&c!='\\'&&c!='|'&&c!='?'&&c!='*'&&c!=':'&&c!='"'&&c!='<'&&c!='>') { cfgNewName+=c; return true; }
            if (editNameFocus&&c>=32) { editName+=c; return true; }
            if (searchFocus&&c>=32)   { searchQuery+=c; return true; }
            return super.charTyped(c,mods);
        }

        // ── HSV helpers ───────────────────────────────────────────────────────
        private void applyEditColor() {
            if (editTheme==null) return;
            int col=hsvToRgb(editH,editS,editV);
            if(editChannel==0)editTheme.color1=col;else if(editChannel==1)editTheme.color2=col;else editTheme.color3=col;
            editTheme.twoTone=editType>=1; editTheme.threeTone=editType==2; editTheme.bgOn=Theme.blendAlpha(editTheme.color1,20);
        }
        private void loadChannelToHSV() {
            if (editTheme==null) return;
            int col=editChannel==0?editTheme.color1:editChannel==1?editTheme.color2:editTheme.color3;
            float[] hsv=java.awt.Color.RGBtoHSB(r(col),g(col),b(col),null);
            editH=hsv[0]; editS=hsv[1]; editV=hsv[2];
        }
        private static int hsvToRgb(float h, float s, float v) { java.awt.Color c=java.awt.Color.getHSBColor(h,s,v); return rgba(c.getRed(),c.getGreen(),c.getBlue(),255); }

        // ── Scripts ───────────────────────────────────────────────────────────
        private void toggleScript(ScriptFile s) { if (!s.loaded) loadScript(s); else unloadScript(s); }
        private void loadScript(ScriptFile s) {
            try {
                ScriptEngine eng=new ScriptEngineManager().getEngineByName("javascript");
                if (eng==null) { chat("§cJS engine not found!");return; }
                eng.eval(buildAPI());
                eng.eval("if(typeof onEnable==='undefined')function onEnable(){}");
                eng.eval("if(typeof onTick==='undefined')function onTick(){}");
                eng.eval("if(typeof onDisable==='undefined')function onDisable(){}");
                eng.eval(new String(Files.readAllBytes(Paths.get(s.path))));
                s.engine=eng;s.loaded=true;
                try { ((Invocable)eng).invokeFunction("onEnable"); } catch (NoSuchMethodException ignored) {}
                chat("§a✓ Loaded: §e"+s.name);
            } catch (Exception e) { chat("§c✗ "+s.name+": "+e.getMessage()); }
        }
        private void unloadScript(ScriptFile s) {
            if (s.engine!=null) try { ((Invocable)s.engine).invokeFunction("onDisable"); } catch(Exception ignored){}
            s.engine=null;s.loaded=false;chat("§7Unloaded: "+s.name);
        }
        private String buildAPI() {
            return "var MC=Java.type('net.minecraft.client.MinecraftClient');" +
                    "var SCR=Java.type('com.example.examplemod.Module.imlp.ClickGUI.ClickGUIScreen');" +
                    "function print_chat(m){var p=SCR.getPlayer();if(p)p.sendMessage(net.minecraft.text.Text.literal(String(m)),false);}" +
                    "function log(m){java.lang.System.out.println('[Script] '+m);}" +
                    "function get_player_x(){var p=SCR.getPlayer();return p?p.getX():0;}" +
                    "function get_player_y(){var p=SCR.getPlayer();return p?p.getY():0;}" +
                    "function get_player_z(){var p=SCR.getPlayer();return p?p.getZ():0;}" +
                    "function get_health(){var p=SCR.getPlayer();return p?p.getHealth():0;}" +
                    "function set_sprinting(b){var p=SCR.getPlayer();if(p)p.setSprinting(b);}" +
                    "function is_on_ground(){var p=SCR.getPlayer();return p?p.isOnGround():false;}" +
                    "function send_chat(m){var p=SCR.getPlayer();if(p)p.networkHandler.sendChatMessage(String(m));}";
        }
        public static PlayerEntity getPlayer() { MinecraftClient mc=MinecraftClient.getInstance(); return mc!=null?mc.player:null; }
        private void toggleClass(ScriptFile s) {
            if (!s.loaded) {
                try {
                    byte[] bytes=Files.readAllBytes(Paths.get(s.path));
                    String cn=readClassName(bytes);
                    if (cn==null) throw new Exception("Cannot read class name");
                    if (bytes.length>8&&((bytes[6]&0xFF)<<8|(bytes[7]&0xFF))>61){bytes[6]=0;bytes[7]=61;}
                    BCLoader ldr=new BCLoader(getClass().getClassLoader()); ldr.add(cn,bytes);
                    s.classInstance=ldr.loadClass(cn).getDeclaredConstructor().newInstance(); s.loaded=true;
                    if (s.classInstance instanceof Module) Client.modules.add((Module)s.classInstance);
                    chat("§a✓ Class: §f"+s.name);
                } catch (Exception e) { chat("§c✗ Class: §f"+s.name+" ("+e.getClass().getSimpleName()+")"); }
            } else {
                if (s.classInstance instanceof Module) Client.modules.remove(s.classInstance);
                s.classInstance=null;s.loaded=false;chat("§7Unloaded class: "+s.name);
            }
        }
        private String readClassName(byte[] b) {
            try {
                int off=8,n=((b[off]&0xFF)<<8)|(b[off+1]&0xFF);off+=2;
                String[] cp=new String[n];
                for(int i=1;i<n;i++){
                    int tag=b[off++]&0xFF;
                    if(tag==1){int l=((b[off]&0xFF)<<8)|(b[off+1]&0xFF);off+=2;cp[i]=new String(b,off,l,"UTF-8");off+=l;}
                    else if(tag==7){cp[i]="C:"+(((b[off]&0xFF)<<8)|(b[off+1]&0xFF));off+=2;}
                    else if(tag==3||tag==4||tag==9||tag==10||tag==11||tag==12)off+=4;
                    else if(tag==5||tag==6){off+=8;i++;}
                    else if(tag==8||tag==16)off+=2;
                    else if(tag==15)off+=3;
                    else if(tag==18)off+=4;
                    else return null;
                }
                off+=2;String cc=cp[((b[off]&0xFF)<<8)|(b[off+1]&0xFF)];
                if(cc!=null&&cc.startsWith("C:")){String nm=cp[Integer.parseInt(cc.substring(2))];if(nm!=null)return nm.replace('/','.');}
                return null;
            } catch(Exception e){return null;}
        }

        // ── Draw utils ────────────────────────────────────────────────────────
        private void drawShadow(DrawContext ctx, int x, int y, int w, int h, int rad) {
            for (int i=rad;i>0;i--) { int a=(int)(70.0*(rad-i+1)/rad); ctx.fill(x-i,y-i,x+w+i,y+h+i,rgba(0,0,0,a)); }
        }
        private void drawRainbowDot(DrawContext ctx, int x, int y, int size) {
            long t=System.currentTimeMillis()%4000L;
            for (int i=0;i<size;i++) { float hue=((t/4000f)+(float)i/size*0.6f)%1f; java.awt.Color c=java.awt.Color.getHSBColor(hue,0.8f,1f); ctx.fill(x+i,y,x+i+1,y+size,rgba(c.getRed(),c.getGreen(),c.getBlue(),255)); }
        }
        private void chat(String msg) { if(client!=null&&client.player!=null) client.player.sendMessage(Text.literal(msg),false); }
        private net.minecraft.client.font.TextRenderer textRenderer(){return client.textRenderer;}
        private void drawText(DrawContext ctx,String text,int x,int y,int color){ctx.drawText(client.textRenderer,text,x,y,color,true);}
        private void drawCenteredText(DrawContext ctx,String text,int cx2,int y,int color){ctx.drawText(client.textRenderer,text,cx2-client.textRenderer.getWidth(text)/2,y,color,true);}
        private List<Module> getMods(Category c){List<Module> l=new ArrayList<>();for(Module m:Client.modules)if(m.getCategory()==c)l.add(m);return l;}
        private boolean hasSettings(Module m){return !SettingManager.getSettingsForModule(m).isEmpty();}
        private String cap(String s){return s.isEmpty()?s:s.substring(0,1).toUpperCase()+s.substring(1).toLowerCase();}
        private String truncate(String s,int maxW){if(client.textRenderer.getWidth(s)<=maxW)return s;while(client.textRenderer.getWidth(s+"..")>maxW&&!s.isEmpty())s=s.substring(0,s.length()-1);return s+"..";}

        @SuppressWarnings("unchecked")
        private boolean clickSetting(Module mod, int x, int y, int btn) {
            List<Setting<?>> ss=SettingManager.getSettingsForModule(mod);
            int sy=setY+26,sw=190;
            for (Setting<?> s : ss) {
                if (x>=setX&&x<=setX+sw&&y>=sy&&y<=sy+26&&btn==0) {
                    if (s.getValue() instanceof Boolean) { ((Setting<Boolean>)s).setValue(!(Boolean)s.getValue());return true; }
                    else if (s.getValue() instanceof Number&&s.hasMinMax()) { dragS=s;dragSl=true;return true; }
                    else if (s.getValue() instanceof String) { String cv=(String)s.getValue(); String[] opts=s.getOptions(); if(opts==null||opts.length==0)return true; int idx=0; for(int i=0;i<opts.length;i++)if(opts[i].equals(cv)){idx=i;break;} ((Setting<String>)s).setValue(opts[idx>=opts.length-1?0:idx+1]);return true; }
                }
                sy+=28;
            }
            return false;
        }

        // ── Color helpers ─────────────────────────────────────────────────────
        private static int rgba(int r,int g,int b,int a){return(a<<24)|(r<<16)|(g<<8)|b;}
        private static int r(int c){return(c>>16)&0xFF;}
        private static int g(int c){return(c>>8)&0xFF;}
        private static int b(int c){return c&0xFF;}
        private static int clamp(int v,int min,int max){return Math.max(min,Math.min(max,v));}
        private static String getCatIcon(Category cat){
            return switch(cat){case COMBAT->"⚔";case MOVEMENT->"🏃";case RENDER->"✦";case PLAYER->"👤";case MISC->"⚙";default->"•";};
        }
    }
}