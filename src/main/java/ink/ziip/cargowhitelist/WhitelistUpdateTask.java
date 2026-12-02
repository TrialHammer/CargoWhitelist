package ink.ziip.cargowhitelist;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class WhitelistUpdateTask extends BaseTask {
    private static final OkHttpClient CLIENT = new OkHttpClient();
    private static final long MAX_RESPONSE_BYTES = 4L * 1024 * 1024;
    private final CargoWhitelist plugin;
    private final CargoWhitelist.Settings settings;
    private final AtomicBoolean running = new AtomicBoolean();

    WhitelistUpdateTask(CargoWhitelist plugin, CargoWhitelist.Settings settings) {
        super(settings.period());
        this.plugin = plugin;
        this.settings = settings;
    }

    @Override
    public void run() {
        if (!started || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            if ("master".equals(settings.mode())) {
                runMaster();
            } else {
                runSlave();
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[Whitelist] 本轮同步失败，保留上次名单（" + e.getClass().getSimpleName() + "）");
        } finally {
            running.set(false);
        }
    }

    // ==================================================================
    // 主机：腾讯文档 -> 本地 + wiki
    // ==================================================================

    private void runMaster() throws IOException {
        if (!settings.tencent().enabled) return;

        List<WhitelistEntry> entries;
        try {
            entries = new TencentDocsClient(settings.tencent(), settings.period()).fetchWhitelist();
        } catch (Exception e) {
            plugin.getLogger().warning("[Master] 读取腾讯文档失败（" + e.getClass().getSimpleName() + "）");
            return;
        }

        // 关键安全保护：若本轮未拿到任何数据（权限/网络异常等），不做任何删除
        if (entries.isEmpty()) {
            plugin.getLogger()
                    .warning("[Master] 腾讯文档未返回任何数据，跳过本轮以避免误删");
            return;
        }

        Set<String> activeIds = new HashSet<>();
        Set<String> revokedIds = new HashSet<>();
        for (WhitelistEntry e : entries) {
            if (!e.isValid() || !CargoWhitelist.isValidName(e.getId())) continue;
            if (e.isActive()) {
                activeIds.add(e.getId());
            } else {
                revokedIds.add(e.getId());
            }
        }

        revokedIds.removeAll(activeIds);
        if (!plugin.applySync(this, activeIds, revokedIds)) return;

        plugin.getLogger().info("[Master] 本地白名单已同步：在册 " + activeIds.size()
                + "，撤销 " + revokedIds.size());

        if (started && settings.wiki().enabled && !settings.wiki().page.isEmpty()) {
            try {
                new MediaWikiClient(settings.wiki()).sync(entries);
            } catch (Exception e) {
                plugin.getLogger().warning("[Master] Wiki 同步失败（" + e.getClass().getSimpleName() + "）");
            }
        }
    }

    // ==================================================================
    // 从机：保留原有 wiki 抓取逻辑
    // ==================================================================

    private void runSlave() throws IOException {
        if (settings.verified().isBlank() || settings.revoked().isBlank()) return;
        // Validate both snapshots before changing any login decision or the cache.
        Set<String> active = fetchNames(settings.verified());
        Set<String> revoked = fetchNames(settings.revoked());
        plugin.applySync(this, active, revoked);
    }

    private static Set<String> fetchNames(String url) throws IOException {
        Request request = new Request.Builder().url(url).build();
        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Invalid response");
            var source = response.body().source();
            if (source.request(MAX_RESPONSE_BYTES + 1)) throw new IOException("Response too large");
            return parseNames(source.readUtf8());
        }
    }

    static Set<String> parseNames(String json) throws IOException {
        JSONArray rows = JSONArray.parseArray(json);
        if (rows == null) throw new IOException("Invalid snapshot");
        Set<String> names = new HashSet<>();
        for (Object row : rows) {
            if (!(row instanceof JSONObject entry) || !(entry.get("ID") instanceof String name)
                    || !CargoWhitelist.isValidName(name)) {
                throw new IOException("Invalid snapshot row");
            }
            names.add(name);
        }
        return names;
    }
}
