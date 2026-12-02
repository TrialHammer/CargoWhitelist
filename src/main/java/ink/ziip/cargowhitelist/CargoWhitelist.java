package ink.ziip.cargowhitelist;

import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

public final class CargoWhitelist extends JavaPlugin {
    private static final String KICK_DEFAULT = "§c你不在白名单中，请联系管理员申请。";
    private static final String DATA_VERSION = "data-version";
    private static CargoWhitelist instance;

    private volatile State state;
    private ConfigDisk.Snapshot dataDisk;
    private WhitelistUpdateTask syncTask;

    record Settings(boolean enforce, String kick, String mode, int period, String verified, String revoked,
                    Config.Tencent tencent, Config.Wiki wiki) {}
    private record State(Settings settings, Set<String> synced, Set<String> manual) {}

    @Override
    public void onEnable() {
        instance = this;
        getServer().getPluginManager().registerEvents(new PlayerListener(), this);

        PluginCommand cw = getCommand("cw");
        if (cw != null) {
            WhitelistCommand exec = new WhitelistCommand();
            cw.setExecutor(exec);
            cw.setTabCompleter(exec);
        }

        try {
            reloadAll();
        } catch (IOException e) {
            getLogger().severe("白名单未加载，登录暂时关闭。请修复文件后从控制台运行 /cw reload。 " + e.getMessage());
        }
    }

    synchronized void reloadAll() throws IOException {
        Path folder = getDataFolder().toPath();
        var config = ConfigYaml.prepare(folder.resolve("config.yml"), ConfigYaml.resource(this, "config.yml"),
                "config-version", Set.of("whitelist", "manual-whitelist"), (yaml, version) -> {
                    // Before versioning, unspecified integrations were disabled in existing installs.
                    if (!yaml.contains("mode")) yaml.set("mode", "slave");
                    for (String integration : List.of("tencent", "wiki")) {
                        if (!yaml.contains(integration) || yaml.isConfigurationSection(integration)) {
                            String key = integration + ".enabled";
                            if (!yaml.contains(key)) yaml.set(key, false);
                        }
                    }
                });
        YamlConfiguration yaml = config.yaml();
        var disk = ConfigDisk.read(folder.resolve("data.yml"));
        var data = disk.exists() ? ConfigYaml.parse(disk.original(), "data.yml") : new YamlConfiguration();
        int version = ConfigYaml.version(data, DATA_VERSION);
        if (version > 1) throw new IOException("data.yml 版本高于当前插件支持的版本");

        requireMap(yaml, "tencent");
        requireMap(yaml, "wiki");
        if (yaml.contains("enabled") && !yaml.isBoolean("enabled")) {
            throw new IOException("config.yml 中的 enabled 必须为 true 或 false");
        }
        int period = yaml.getInt("update-period", 3600);
        if (period < 1 || !yaml.isInt("update-period")) {
            throw new IOException("config.yml 中的 update-period 必须为正整数");
        }
        String mode = yaml.getString("mode", "slave").trim().toLowerCase(Locale.ROOT);
        if (!List.of("master", "slave").contains(mode)) throw new IOException("mode 必须为 master 或 slave");
        var tencent = loadTencentConfig(yaml);
        String at = data.getString("access-token", "");
        if (!at.isBlank()) tencent.accessToken = at;
        String rt = data.getString("refresh-token", "");
        if (!rt.isBlank()) tencent.refreshToken = rt;
        var settings = new Settings(yaml.getBoolean("enabled", true), yaml.getString("kicked-message", KICK_DEFAULT),
                mode, period, yaml.getString("verified-players", ""), yaml.getString("revoked-players", ""),
                tencent, loadWikiConfig(yaml));
        Set<String> synced = names(data.contains("whitelist") ? data : yaml, "whitelist");
        Set<String> manual = names(data.contains("manual-whitelist") ? data : yaml, "manual-whitelist");
        boolean migrateData = !disk.exists() || version < 1
                || !data.contains("whitelist") || !data.contains("manual-whitelist");
        config.save(getLogger());
        if (migrateData) {
            data.set(DATA_VERSION, 1);
            data.set("whitelist", sorted(synced));
            data.set("manual-whitelist", sorted(manual));
            disk = save(disk, data, ".v" + version);
        }

        if (syncTask != null) syncTask.stop();
        dataDisk = disk;
        state = new State(settings, synced, manual);
        syncTask = new WhitelistUpdateTask(this, settings);
        syncTask.start();
    }

    private static void requireMap(YamlConfiguration config, String path) throws IOException {
        if (config.contains(path) && !config.isConfigurationSection(path)) {
            throw new IOException("config.yml 中的 " + path + " 必须为 YAML 映射");
        }
    }

    private static Set<String> names(YamlConfiguration yaml, String path) throws IOException {
        if (!yaml.contains(path)) return Set.of();
        if (!yaml.isList(path)) throw new IOException(path + " 必须为名单列表");
        Set<String> names = new TreeSet<>();
        for (Object entry : yaml.getList(path)) {
            if (!(entry instanceof String name) || !isValidName(name.trim())) {
                throw new IOException(path + " 中有无效的玩家名");
            }
            names.add(name.trim());
        }
        return Set.copyOf(names);
    }

    static boolean isValidName(String name) {
        return name != null && name.matches("^#?[A-Za-z0-9_]{1,32}$");
    }

    private static List<String> sorted(Set<String> names) {
        return names.stream().sorted().toList();
    }

    private static Config.Tencent loadTencentConfig(YamlConfiguration config) {
        Config.Tencent t = new Config.Tencent();
        ConfigurationSection ts = config.getConfigurationSection("tencent");
        if (ts != null) {
            t.enabled = ts.getBoolean("enabled", false);
            t.clientId = ts.getString("client-id", "");
            t.clientSecret = ts.getString("client-secret", "");
            t.accessToken = ts.getString("access-token", "");
            t.refreshToken = ts.getString("refresh-token", "");
            t.openId = ts.getString("open-id", "");
            t.fileId = ts.getString("file-id", "");
            t.encodedId = ts.getString("encoded-id", "");
            t.sheetId = ts.getString("sheet-id", "");
            t.source = ts.getString("source", "auto");
            t.operatorDefault = ts.getString("operator-default", "腾讯文档同步");
            t.headerRow = ts.getInt("header-row", 1);

            ConfigurationSection cols = ts.getConfigurationSection("columns");
            if (cols != null) {
                for (String key : cols.getKeys(false)) {
                    t.columns.put(key, cols.getString(key, ""));
                }
            }
            t.activeValues = ts.getStringList("status.active-values");
            t.revokedValues = ts.getStringList("status.revoked-values");

            List<Map<?, ?>> sheetMaps = ts.getMapList("sheets");
            for (Map<?, ?> m : sheetMaps) {
                Config.SheetSpec spec = new Config.SheetSpec();
                spec.title = asString(m.get("title"));
                spec.id = asString(m.get("id"));
                String st = asString(m.get("status"));
                spec.status = st.isEmpty() ? "auto" : st;
                t.sheets.add(spec);
            }
        }
        return t;
    }

    private static Config.Wiki loadWikiConfig(YamlConfiguration config) {
        Config.Wiki w = new Config.Wiki();
        ConfigurationSection ws = config.getConfigurationSection("wiki");
        if (ws != null) {
            w.enabled = ws.getBoolean("enabled", false);
            w.apiUrl = ws.getString("api-url", w.apiUrl);
            w.username = ws.getString("username", "");
            w.password = ws.getString("password", "");
            w.page = ws.getString("page", "");
            w.summary = ws.getString("summary", w.summary);
            w.autoRevoke = ws.getBoolean("auto-revoke", true);
        }
        return w;
    }

    private static String asString(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }


    @Override
    public synchronized void onDisable() {
        if (syncTask != null) syncTask.stop();
        syncTask = null;
    }

    String denial(String name) {
        State current = state;
        if (current == null) return "§c白名单暂不可用，请联系管理员。";
        return !current.settings.enforce() || current.synced.contains(name) || current.manual.contains(name)
                ? null : current.settings.kick();
    }

    Config.Wiki wiki() {
        State current = state;
        return current != null ? current.settings.wiki() : new Config.Wiki();
    }

    public static CargoWhitelist getInstance() {
        return instance;
    }

    Set<String> manualWhitelist() {
        State current = state;
        return current == null ? Set.of() : current.manual;
    }

    synchronized void setManual(String name, boolean add) throws IOException {
        State old = state;
        if (old == null) throw new IOException("请先修复配置并运行 /cw reload");
        var names = new TreeSet<>(old.manual);
        if (!(add ? names.add(name) : names.remove(name))) return;
        updateData(data -> data.set("manual-whitelist", sorted(names)));
        state = new State(old.settings, old.synced, Set.copyOf(names));
    }

    synchronized boolean applySync(WhitelistUpdateTask task, Set<String> active, Set<String> revoked) throws IOException {
        if (task != syncTask) return false;
        State old = state;
        var names = new TreeSet<>(old.synced);
        names.addAll(active);
        names.removeAll(revoked);
        if (!names.equals(old.synced)) {
            updateData(data -> data.set("whitelist", sorted(names)));
            state = new State(old.settings, Set.copyOf(names), old.manual);
        }
        return true;
    }

    static void persistTencentTokens(Config.Tencent source) {
        CargoWhitelist plugin = getInstance();
        synchronized (plugin) {
            State current = plugin.state;
            if (plugin.syncTask == null || current == null || source != current.settings.tencent()) return;
            try {
                plugin.updateData(data -> {
                    data.set("access-token", source.accessToken);
                    if (!source.refreshToken.isBlank()) data.set("refresh-token", source.refreshToken);
                });
            } catch (IOException e) {
                plugin.getLogger().warning("无法保存刷新后的腾讯文档令牌。请检查 data.yml，避免重启后使用过期令牌。");
            }
        }
    }

    private void updateData(Consumer<YamlConfiguration> change) throws IOException {
        YamlConfiguration candidate = ConfigYaml.parse(dataDisk.original(), "data.yml");
        change.accept(candidate);
        dataDisk = save(dataDisk, candidate, null);
    }

    private ConfigDisk.Snapshot save(ConfigDisk.Snapshot disk, YamlConfiguration yaml, String suffix) throws IOException {
        byte[] replacement = ConfigYaml.serialize(yaml);
        Path backup = disk.save(replacement, suffix);
        if (backup != null) getLogger().info("白名单文件升级备份 " + backup.getFileName());
        return new ConfigDisk.Snapshot(disk.path(), replacement);
    }
}
