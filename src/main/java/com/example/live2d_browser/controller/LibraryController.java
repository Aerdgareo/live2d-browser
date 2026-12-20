package com.example.live2d_browser.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriUtils;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/**
 * 独立 Live2D 模型浏览器后端。
 *
 * - 内置库引用写在 application.properties 的 library.roots，另外自动附带项目自带的 library 目录
 * - 支持临时「导入库」追加目录（记录在用户目录的配置文件里）
 * - 模型文件通过 /library/model/{id}/** 代理给 live2d-widget 加载
 * - 购物车导出：把选中的模型复制到 exports/live2d-models-时间戳/ 下的一个文件夹里
 */
@RestController
@RequestMapping("/library")
public class LibraryController {

    /** 模型条目：id 为「库序号|相对目录」的 Base64URL 编码 */
    public record Entry(String id, String name, String dir, String setting, int root) {
    }

    public record PathRequest(String path) {
    }

    public record ExportRequest(List<String> ids, String name) {
    }

    private record RootRef(Path base, String rel) {
    }

    private static final long CACHE_MILLIS = 10 * 60 * 1000L;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final ObjectMapper mapper = new ObjectMapper();
    private final List<Path> builtinRoots = new ArrayList<>();
    private final List<Path> roots = new CopyOnWriteArrayList<>();
    private final Path rootsFile;
    private final Path exportDir;
    private final Path localRoot;

    private volatile List<Entry> cache = List.of();
    private volatile long cachedAt = 0L;

    public LibraryController(@Value("${library.roots:}") String rootsConfig,
                             @Value("${library.local:./library}") String local,
                             @Value("${library.roots-file:}") String rootsFileConfig,
                             @Value("${library.export:./exports}") String export) {
        for (String part : rootsConfig.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Path path = Path.of(trimmed).toAbsolutePath().normalize();
            if (!containsPath(builtinRoots, path)) {
                builtinRoots.add(path);
            }
        }
        Path localDir = Path.of(local).toAbsolutePath().normalize();
        this.localRoot = localDir;
        if (!containsPath(builtinRoots, localDir)) {
            builtinRoots.add(localDir);
        }
        try {
            Files.createDirectories(localDir);
        } catch (IOException ignored) {
            // 建不出来也不影响其他库
        }
        roots.addAll(builtinRoots);

        String rootsFileValue = rootsFileConfig == null || rootsFileConfig.isBlank()
                ? Path.of(System.getProperty("user.home"), ".live2d-browser-roots.json").toString()
                : rootsFileConfig;
        this.rootsFile = Path.of(rootsFileValue).toAbsolutePath().normalize();
        this.exportDir = Path.of(export).toAbsolutePath().normalize();

        loadImportedRoots();
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "roots", rootInfoList(),
                "export", exportDir.toString(),
                "rootsFile", rootsFile.toString(),
                "cachedModels", cache.size()
        );
    }

    @GetMapping("/roots")
    public Map<String, Object> roots() {
        return Map.of("roots", rootInfoList());
    }

    /** 追加一个库目录（只记录引用，不动磁盘文件） */
    @PostMapping("/import")
    public Map<String, Object> importRoot(@RequestBody PathRequest request) {
        if (request == null || request.path() == null || request.path().isBlank()) {
            return Map.of("ok", false, "message", "请填写模型库目录路径");
        }
        Path path;
        try {
            path = Path.of(request.path().trim()).toAbsolutePath().normalize();
        } catch (Exception e) {
            return Map.of("ok", false, "message", "路径格式不正确：" + request.path());
        }
        if (!Files.isDirectory(path)) {
            return Map.of("ok", false, "message", "目录不存在：" + path);
        }
        if (containsPath(roots, path)) {
            return Map.of("ok", true, "message", "该目录已经在库列表中：" + path, "roots", rootInfoList());
        }
        roots.add(path);
        persistRoots();
        clearCache();
        return Map.of("ok", true, "message", "已导入模型库：" + path, "roots", rootInfoList());
    }

    /** 移除库引用；内置库和自带目录不可移除 */
    @PostMapping("/remove-root")
    public Map<String, Object> removeRoot(@RequestBody PathRequest request) {
        if (request == null || request.path() == null || request.path().isBlank()) {
            return Map.of("ok", false, "message", "请提供要移除的库路径");
        }
        Path path;
        try {
            path = Path.of(request.path().trim()).toAbsolutePath().normalize();
        } catch (Exception e) {
            return Map.of("ok", false, "message", "路径格式不正确：" + request.path());
        }
        if (containsPath(builtinRoots, path)) {
            return Map.of("ok", false, "message", "内置库不能移除，可在 application.properties 的 library.roots 中修改");
        }
        boolean removed = roots.removeIf(root -> root.toString().equalsIgnoreCase(path.toString()));
        if (!removed) {
            return Map.of("ok", false, "message", "库列表中不存在该目录：" + path);
        }
        persistRoots();
        clearCache();
        return Map.of("ok", true, "message", "已移除库引用（磁盘文件保留）：" + path, "roots", rootInfoList());
    }

    /** 扫描并返回模型列表 */
    @GetMapping("/list")
    public Map<String, Object> list(@RequestParam(defaultValue = "false") boolean refresh) throws IOException {
        List<Entry> all = loadEntries(refresh);
        int shown = Math.min(all.size(), 2000);
        List<Map<String, Object>> items = new ArrayList<>(shown);
        for (int i = 0; i < shown; i++) {
            Entry e = all.get(i);
            items.add(Map.of(
                    "index", i,
                    "id", e.id(),
                    "name", e.name(),
                    "dir", e.dir(),
                    "root", e.root()
            ));
        }
        return Map.of(
                "total", all.size(),
                "shown", shown,
                "roots", rootInfoList(),
                "export", exportDir.toString(),
                "local", localRoot.toString(),
                "items", items
        );
    }

    /** live2d-widget 需要的模型清单 */
    @GetMapping("/model_list.json")
    public Map<String, Object> modelList() throws IOException {
        List<Entry> all = loadEntries(false);
        List<String> models = new ArrayList<>(all.size());
        List<String> messages = new ArrayList<>(all.size());
        for (Entry e : all) {
            models.add(e.id());
            messages.add(e.name());
        }
        return Map.of("models", models, "messages", messages);
    }

    /**
     * 代理模型文件：
     * /library/model/{id}/index.json  -> 模型配置文件（.model3.json / .model.json 的内容）
     * /library/model/{id}/其他路径      -> 模型目录里的原始文件（贴图、动作、物理等）
     */
    @GetMapping("/model/{id}/**")
    public ResponseEntity<?> serve(@PathVariable String id, HttpServletRequest request) throws IOException {
        RootRef ref = decode(id);
        if (ref == null) {
            return ResponseEntity.notFound().build();
        }
        String marker = "/library/model/" + id + "/";
        String uri = request.getRequestURI();
        int at = uri.indexOf(marker);
        String rest = at >= 0 ? uri.substring(at + marker.length()) : "";
        rest = UriUtils.decode(rest, StandardCharsets.UTF_8);

        Path dir = ref.base().resolve(ref.rel()).normalize();
        if (!dir.startsWith(ref.base()) || rest.isBlank()) {
            return ResponseEntity.notFound().build();
        }

        if (rest.equals("index.json")) {
            Path setting = findSettingFile(dir);
            if (setting == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .body(new FileSystemResource(setting));
        }

        Path file = dir.resolve(rest).normalize();
        if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(mediaType(file))
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=3600")
                .body(new FileSystemResource(file));
    }

    /**
     * 购物车导出：把勾选的模型直接复制到同一文件夹
     * exports/live2d-models-时间戳/模型名/...
     */
    @PostMapping("/export")
    public Map<String, Object> export(@RequestBody ExportRequest request) throws IOException {
        List<String> ids = request == null || request.ids() == null ? List.of() : request.ids();
        if (ids.isEmpty()) {
            return Map.of("ok", false, "message", "购物车还是空的，先把模型加进来");
        }

        List<Entry> all = loadEntries(false);
        Map<String, Entry> byId = new HashMap<>();
        for (Entry entry : all) {
            byId.put(entry.id(), entry);
        }

        String prefix = request.name() == null || request.name().isBlank()
                ? "live2d-models"
                : safeName(request.name());
        Path target = exportDir.resolve(prefix + "-" + LocalDateTime.now().format(STAMP));
        int suffix = 2;
        while (Files.exists(target)) {
            target = exportDir.resolve(prefix + "-" + LocalDateTime.now().format(STAMP) + "-" + suffix++);
        }
        Files.createDirectories(target);

        List<String> exported = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String id : ids) {
            Entry entry = byId.get(id);
            RootRef ref = decode(id);
            if (entry == null || ref == null) {
                missing.add(id);
                continue;
            }
            Path source = ref.base().resolve(ref.rel()).normalize();
            if (!source.startsWith(ref.base()) || !Files.isDirectory(source)) {
                missing.add(entry.name());
                continue;
            }
            String name = safeName(entry.name());
            Path dest = target.resolve(name);
            int n = 2;
            while (Files.exists(dest)) {
                dest = target.resolve(name + "-" + n++);
            }
            copyDirectory(source, dest);
            exported.add(dest.getFileName().toString());
        }

        String message;
        if (exported.isEmpty()) {
            message = "没有导出任何模型，请刷新列表后重试";
        } else if (missing.isEmpty()) {
            message = "已导出 " + exported.size() + " 个模型到：" + target;
        } else {
            message = "已导出 " + exported.size() + " 个模型，" + missing.size() + " 个失效，目录：" + target;
        }
        return Map.of(
                "ok", !exported.isEmpty(),
                "message", message,
                "path", target.toString(),
                "count", exported.size(),
                "names", exported,
                "missing", missing
        );
    }

    /** 打开导出目录（只允许打开导出根目录下的文件夹） */
    @PostMapping("/open-folder")
    public Map<String, Object> openFolder(@RequestBody PathRequest request) {
        if (request == null || request.path() == null || request.path().isBlank()) {
            return Map.of("ok", false, "message", "缺少文件夹路径");
        }
        Path target;
        try {
            target = Path.of(request.path().trim()).toAbsolutePath().normalize();
        } catch (Exception e) {
            return Map.of("ok", false, "message", "路径格式不正确");
        }
        if (!target.startsWith(exportDir) && !target.startsWith(localRoot)) {
            return Map.of("ok", false, "message", "只能打开导出目录或自带模型目录");
        }
        if (!Files.isDirectory(target)) {
            return Map.of("ok", false, "message", "文件夹不存在：" + target);
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(target.toFile());
            } else {
                new ProcessBuilder("explorer.exe", target.toString()).start();
            }
            return Map.of("ok", true, "message", "已打开：" + target);
        } catch (Exception e) {
            return Map.of("ok", false, "message", "打不开文件夹：" + e.getMessage());
        }
    }

    // ==================== 内部方法 ====================
    private static boolean containsPath(List<Path> list, Path path) {
        for (Path item : list) {
            if (item.toString().equalsIgnoreCase(path.toString())) {
                return true;
            }
        }
        return false;
    }

    private List<Map<String, Object>> rootInfoList() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Path path : roots) {
            boolean builtin = containsPath(builtinRoots, path);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("index", list.size());
            item.put("path", path.toString());
            item.put("exists", Files.isDirectory(path));
            item.put("isDefault", builtin);
            item.put("tag", builtin ? "内置库" : "导入库");
            list.add(item);
        }
        return list;
    }

    private void clearCache() {
        cache = List.of();
        cachedAt = 0L;
    }

    private void loadImportedRoots() {
        if (!Files.isRegularFile(rootsFile)) {
            return;
        }
        try {
            JsonNode node = mapper.readTree(Files.readString(rootsFile, StandardCharsets.UTF_8));
            for (JsonNode item : node) {
                Path path = Path.of(item.asText()).toAbsolutePath().normalize();
                if (!containsPath(roots, path)) {
                    roots.add(path);
                }
            }
        } catch (Exception ignored) {
            // 配置文件损坏时忽略，保持内置库可用
        }
    }

    private void persistRoots() {
        try {
            ArrayNode array = mapper.createArrayNode();
            for (Path path : roots) {
                if (!containsPath(builtinRoots, path)) {
                    array.add(path.toString());
                }
            }
            Path parent = rootsFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(rootsFile, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(array),
                    StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // 保存失败不影响本次会话
        }
    }

    private String encodeId(int rootIndex, String rel) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((rootIndex + "|" + rel).getBytes(StandardCharsets.UTF_8));
    }

    private RootRef decode(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(id), StandardCharsets.UTF_8);
            int bar = decoded.indexOf('|');
            if (bar <= 0) {
                return null;
            }
            int index = Integer.parseInt(decoded.substring(0, bar));
            if (index < 0 || index >= roots.size()) {
                return null;
            }
            return new RootRef(roots.get(index), decoded.substring(bar + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private List<Entry> loadEntries(boolean refresh) throws IOException {
        long now = System.currentTimeMillis();
        if (!refresh && !cache.isEmpty() && now - cachedAt < CACHE_MILLIS) {
            return cache;
        }
        synchronized (this) {
            if (!refresh && !cache.isEmpty() && now - cachedAt < CACHE_MILLIS) {
                return cache;
            }
            cache = scan();
            cachedAt = System.currentTimeMillis();
            return cache;
        }
    }

    /** 递归扫描全部库目录，同一目录只保留一条配置（优先 .model3.json） */
    private List<Entry> scan() throws IOException {
        Map<String, Entry> byDir = new LinkedHashMap<>();
        for (int rootIndex = 0; rootIndex < roots.size(); rootIndex++) {
            Path base = roots.get(rootIndex);
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(base, 12)) {
                int index = rootIndex;
                stream.filter(Files::isRegularFile)
                        .filter(p -> !inGitDir(p))
                        .filter(this::isModelSetting)
                        .forEach(p -> {
                            Path dir = p.getParent();
                            String rel = base.relativize(dir).toString();
                            if (rel.isBlank()) {
                                return;
                            }
                            String key = index + "|" + rel;
                            String fileName = p.getFileName().toString();
                            Entry old = byDir.get(key);
                            if (old == null || fileName.toLowerCase(Locale.ROOT).endsWith(".model3.json")) {
                                byDir.put(key, new Entry(encodeId(index, rel),
                                        dir.getFileName().toString(), rel, fileName, index));
                            }
                        });
            }
        }
        List<Entry> entries = new ArrayList<>(byDir.values());
        entries.sort(Comparator.comparing(Entry::dir));
        return List.copyOf(entries);
    }

    private boolean inGitDir(Path path) {
        for (Path part : path) {
            if (part.toString().equals(".git")) {
                return true;
            }
        }
        return false;
    }

    private boolean isModelSetting(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".model3.json") || name.endsWith(".model.json");
    }

    private String safeName(String name) {
        String cleaned = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        while (cleaned.endsWith(".")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned.isBlank() ? "model" : cleaned;
    }

    private Path findSettingFile(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> candidates = stream.filter(Files::isRegularFile).filter(this::isModelSetting).toList();
            for (Path path : candidates) {
                if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".model3.json")) {
                    return path;
                }
            }
            return candidates.isEmpty() ? null : candidates.get(0);
        }
    }

    private void copyDirectory(Path source, Path target) throws IOException {
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                Path dest = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private MediaType mediaType(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".json")) {
            return MediaType.APPLICATION_JSON;
        }
        if (name.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return MediaType.IMAGE_JPEG;
        }
        if (name.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
