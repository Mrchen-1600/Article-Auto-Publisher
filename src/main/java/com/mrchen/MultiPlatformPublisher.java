package com.mrchen;

import com.microsoft.playwright.*;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MultiPlatformPublisher {

    private static Properties config = new Properties();
    private static List<String> errorReports = new ArrayList<>();

    public static void main(String[] args) {
        System.out.println("🚀 开始启动多平台自动发布系统...");

        // 1. 加载配置
        loadConfig();

        // 2. 解析 Markdown 文档
        String workspaceDir = config.getProperty("workspace.dir");
        String targetFile = config.getProperty("target.file");
        String filePath = workspaceDir + "/" + targetFile;
        String metaFilePath = filePath + ".meta.json"; // 缓存的AI摘要文件的路径

        Article article = parseMarkdown(filePath);
        if (article == null) {
            System.err.println("❌ 解析文章失败，请检查文件路径: " + filePath);
            return;
        }

        // 全局兜底
        if (article.defaultCategory == null || article.defaultCategory.trim().isEmpty()) {
            article.defaultCategory = config.getProperty("article.default.category", "后端");
        }
        if (article.defaultTags == null || article.defaultTags.trim().isEmpty()) {
            article.defaultTags = config.getProperty("article.default.tags", "后端");
        }

        String coverFile = config.getProperty("target.cover");
        if (coverFile != null && !coverFile.trim().isEmpty()) {
            article.coverPath = Paths.get(workspaceDir, coverFile).toString();
        }
        article.mdFilePath = Paths.get(filePath).toAbsolutePath().toString();

        // 3. AI 智能元数据抽取及缓存处理
        System.out.println("\n-----------------------------------------");
        boolean hasMarkdownMeta = article.summary != null && !article.summary.isEmpty()
                && article.defaultCategory != null && !article.defaultCategory.isEmpty()
                && article.defaultTags != null && !article.defaultTags.isEmpty();
        boolean hasCache = tryLoadMetaCache(metaFilePath, article);

        if (hasCache) {
            System.out.println("📦 状态: [使用本地缓存] (.meta.json)，已跳过 AI 调用！");
        } else if (hasMarkdownMeta) {
            System.out.println("📝 状态: [使用 Markdown 配置] 文档头信息完整，使用全局设置，已跳过 AI 调用！");
            applyFallbackMetadata(article);
        } else {
            System.out.println("🤖 状态: [调用 DeepSeek API] 正在智能抽取元数据...");
            generateMetadataWithAI(article, metaFilePath);
        }
        System.out.println("-----------------------------------------\n");

        // 3.5 加载编程导航必须标签
        String requiredTagsStr = config.getProperty("platform.codefather.required.tags", "");
        if (requiredTagsStr != null && !requiredTagsStr.trim().isEmpty()) {
            article.codefatherRequiredTags = new ArrayList<>();
            for (String tag : requiredTagsStr.split("[,，]")) {
                if (!tag.trim().isEmpty()) {
                    article.codefatherRequiredTags.add(tag.trim());
                }
            }
            System.out.println("📌 编程导航必须标签: " + article.codefatherRequiredTags);
        }

        // 4. 初始化 Playwright
        try (Playwright playwright = Playwright.create()) {
            System.out.println("🌐 正在启动浏览器环境...");
            Path userDataDir = Paths.get(config.getProperty("user.data.dir", "./browser_data"));

            BrowserType.LaunchPersistentContextOptions options = new BrowserType.LaunchPersistentContextOptions()
                    .setHeadless(false)
                    .setViewportSize(960, 600)
                    .setSlowMo(50)
                    .setArgs(java.util.Arrays.asList("--disable-blink-features=AutomationControlled"));

            BrowserContext context = playwright.chromium().launchPersistentContext(userDataDir, options);

            // 隐藏 webdriver 自动化标识，防止语雀等平台滑块验证检测到自动化浏览器
            context.addInitScript("Object.defineProperty(navigator, 'webdriver', {get: () => undefined});");

            // 5. 动态装配并执行启用的发布平台
            List<Publisher> publishers = loadEnabledPublishers();

            if (publishers.isEmpty()) {
                System.out.println("⚠️ 未在配置中检测到任何开启的发布平台，程序结束。");
                return;
            }

            for (Publisher publisher : publishers) {
                System.out.println("\n▶️ 开始分发到平台: " + publisher.getName() + "...");
                Page page = context.newPage();
                try {
                    publisher.publish(page, article, config);
                    System.out.println("✅ [" + publisher.getName() + "] 草稿保存/发布成功！");
                } catch (Exception e) {
                    String errorMsg = "❌ [" + publisher.getName() + "] 发布异常: " + e.getMessage();
                    System.err.println(errorMsg);
                    errorReports.add(errorMsg);

                    try {
                        page.screenshot(new Page.ScreenshotOptions().setPath(Paths.get("error_snapshot_" + publisher.getName() + ".png")));
                        System.out.println("📸 已保存异常截图: error_snapshot_" + publisher.getName() + ".png");
                    } catch (Exception ex) {
                        // ignore
                    }
                } finally {
                    page.close();
                }
            }

            System.out.println("\n🎉 所有启用的平台任务执行完毕！");
            if (!errorReports.isEmpty()) {
                System.out.println("⚠️ 以下平台在发布时遭遇异常，请人工核查：");
                for (String err : errorReports) {
                    System.out.println("  " + err);
                }
            } else {
                System.out.println("🏆 完美执行，全程无错！请在浏览器中确认结果后再关闭本程序。");
            }

            try { Thread.sleep(20000); } catch (InterruptedException ignored) {}
        }
    }

    private static void loadConfig() {
        try (InputStream input = MultiPlatformPublisher.class.getClassLoader().getResourceAsStream("config.properties")) {
            if (input == null) {
                System.err.println("❌ 找不到 config.properties，请确保文件存在于 src/main/resources 目录下。");
                System.exit(1);
            }
            try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                config.load(reader);
            }
        } catch (IOException e) {
            System.err.println("❌ 读取配置文件失败: " + e.getMessage());
            System.exit(1);
        }
    }

    private static Article parseMarkdown(String filePath) {
        try {
            String fullText = Files.readString(Paths.get(filePath), StandardCharsets.UTF_8);
            Article article = new Article();

            String fileName = Paths.get(filePath).getFileName().toString();
            article.title = fileName.replaceAll("(?i)\\.md$", "");

            Pattern pattern = Pattern.compile("(?s)^---\\s*\\n(.*?)\\n---\\s*\\n(.*)");
            Matcher matcher = pattern.matcher(fullText);

            if (matcher.find()) {
                String yaml = matcher.group(1);
                article.content = matcher.group(2).trim();

                for (String line : yaml.split("\\n")) {
                    if (line.startsWith("summary:")) article.summary = line.substring(8).replace("\"", "").trim();
                    if (line.startsWith("tags:")) article.defaultTags = line.substring(5).replace("[", "").replace("]", "").replace("\"", "").trim();
                    if (line.startsWith("category:")) article.defaultCategory = line.substring(9).replace("\"", "").trim();
                }
            } else {
                article.content = fullText.trim();
            }
            return article;
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    // 尝试读取本地缓存 JSON
    private static boolean tryLoadMetaCache(String metaFilePath, Article article) {
        File file = new File(metaFilePath);
        if (!file.exists()) return false;
        try {
            String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            JSONObject metaObj = new JSONObject(content);
            if (metaObj.has("summary") && metaObj.has("juejin_tags")) {
                applyMetadataFromJson(article, metaObj);
                return true;
            }
        } catch (Exception e) {
            System.out.println("⚠️ 缓存文件异常，将被覆盖...");
        }
        return false;
    }

    private static void generateMetadataWithAI(Article article, String metaFilePath) {
        String apiKey = config.getProperty("ai.api.key");
        String apiUrl = config.getProperty("ai.api.url");

        if (apiKey == null || apiKey.trim().isEmpty() || apiUrl == null) {
            System.err.println("⚠️ 缺少 AI 配置参数，使用默认兜底属性。");
            applyFallbackMetadata(article);
            return;
        }

        String textForAi = article.content.length() > 2000 ? article.content.substring(0, 2000) : article.content;

        String prompt = "你是一个专业的技术内容分发引擎核心。请仔细阅读以下文章内容，并根据提供的【各平台候选池】，提取或匹配最适合的信息。\n" +
                "你必须且只能返回纯净的 JSON 数据格式（不带任何额外的解释或问候）。\n\n" +
                "【严格限制与要求】\n" +
                "1. 掘金：分类只能选1个，标签只能选1个，且【分类和标签绝对不能是同一个词】！\n" +
                "2. CSDN：不需要分类，标签推荐选择4-6个，最多6个。\n" +
                "3. 知乎：话题选1-3个。\n" +
                "4. 编程导航：标签推荐选择3-6个，最多6个。\n\n" +
                "【候选池信息】\n" +
                "掘金候选分类：" + config.getProperty("platform.juejin.candidates.categories", "后端,前端") + "\n" +
                "掘金候选标签：" + config.getProperty("platform.juejin.candidates.tags", "Java,架构") + "\n" +
                "CSDN候选标签：" + config.getProperty("platform.csdn.candidates.tags", "java,python") + "\n" +
                "知乎候选话题：" + config.getProperty("platform.zhihu.candidates.topics", "编程") + "\n" +
                "编程导航候选标签：" + config.getProperty("platform.codefather.candidates.tags", "AI,教程") + "\n\n" +
                "【返回格式要求 (必须是标准的JSON)】\n" +
                "{\n" +
                "  \"summary\": \"(生成80字以内的高级摘要，绝对不能超过85个字)\",\n" +
                "  \"juejin_category\": \"(从掘金候选分类中选1个)\",\n" +
                "  \"juejin_tags\": [\"(从掘金候选标签中选1个，不能和分类同名)\"],\n" +
                "  \"csdn_tags\": [\"(从CSDN候选标签中选4-6个)\"],\n" +
                "  \"zhihu_topics\": [\"(从知乎候选话题中选1-3个)\"],\n" +
                "  \"codefather_tags\": [\"(从编程导航候选标签选3-6个)\"]\n" +
                "}\n\n" +
                "【文章内容】：\n" + textForAi;

        try {
            HttpClient client = HttpClient.newHttpClient();
            JSONObject payload = new JSONObject();
            payload.put("model", "deepseek-chat");
            payload.put("temperature", 0.1);

            JSONArray messages = new JSONArray();
            JSONObject userMessage = new JSONObject();
            userMessage.put("role", "user");
            userMessage.put("content", prompt);
            messages.put(userMessage);

            payload.put("messages", messages);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            JSONObject jsonResponse = new JSONObject(response.body());

            String rawAiContent = jsonResponse.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();

            int startIndex = rawAiContent.indexOf("{");
            int endIndex = rawAiContent.lastIndexOf("}");
            if (startIndex == -1 || endIndex == -1) {
                throw new RuntimeException("AI 未返回合法的 JSON 格式");
            }
            String cleanJson = rawAiContent.substring(startIndex, endIndex + 1);

            // 提取封装至独立方法
            JSONObject metaObj = new JSONObject(cleanJson);
            applyMetadataFromJson(article, metaObj);
            System.out.println("✨ AI 元数据映射成功！");

            // 保存缓存到本地
            try {
                Files.writeString(Paths.get(metaFilePath), cleanJson, StandardCharsets.UTF_8);
                System.out.println("💾 AI 元数据已成功缓存至本地：" + new File(metaFilePath).getName());
            } catch (IOException e) {
                System.err.println("⚠️ 保存缓存文件失败: " + e.getMessage());
            }

        } catch (Exception e) {
            System.err.println("❌ AI API 请求失败: " + e.getMessage() + "，将使用全局兜底方案！");
            applyFallbackMetadata(article);
        }
    }

    private static void applyMetadataFromJson(Article article, JSONObject metaObj) {
        String aiSummary = metaObj.optString("summary", "");
        article.summary = aiSummary.isEmpty() ? (article.summary != null && !article.summary.isEmpty() ? article.summary : "文章精彩内容详见正文...") : aiSummary;
        if (article.summary.length() > 95) article.summary = article.summary.substring(0, 95) + "...";

        String jCat = metaObj.optString("juejin_category", "");
        article.juejinCategory = jCat.isEmpty() ? article.defaultCategory : jCat;
        article.juejinTags = parseJsonArrayStr(metaObj, "juejin_tags", article.defaultTags);

        article.csdnTags = parseJsonArrayStr(metaObj, "csdn_tags", article.defaultTags);
        article.zhihuTopics = parseJsonArrayStr(metaObj, "zhihu_topics", article.defaultTags);
        article.codefatherTags = parseJsonArrayStr(metaObj, "codefather_tags", article.defaultTags);
    }

    private static List<String> parseJsonArrayStr(JSONObject obj, String key, String defaultVal) {
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = obj.optJSONArray(key);
            if (arr != null && arr.length() > 0) {
                for (int i = 0; i < arr.length(); i++) {
                    String val = arr.getString(i).trim();
                    if (!val.isEmpty()) list.add(val);
                }
            }
        } catch (Exception e) {}

        if (list.isEmpty() && defaultVal != null && !defaultVal.trim().isEmpty()) {
            String[] splits = defaultVal.split("[,，]");
            for (String s : splits) {
                if (!s.trim().isEmpty()) {
                    list.add(s.trim());
                }
            }
        }
        return list;
    }

    private static void applyFallbackMetadata(Article article) {
        if (article.summary == null || article.summary.isEmpty()) {
            article.summary = "文章精彩内容详见正文...";
        }
        article.juejinCategory = article.defaultCategory;

        List<String> defaultTagList = new ArrayList<>();
        if (article.defaultTags != null) {
            for (String s : article.defaultTags.split("[,，]")) {
                if (!s.trim().isEmpty()) defaultTagList.add(s.trim());
            }
        }

        article.juejinTags = defaultTagList;
        article.csdnTags = defaultTagList;
        article.zhihuTopics = defaultTagList;
        article.codefatherTags = defaultTagList;
    }

    // --- 核心修复：更清晰的加载日志，并让 IDEA 能识别配置文件 ---
    private static List<Publisher> loadEnabledPublishers() {
        List<Publisher> publishers = new ArrayList<>();

        System.out.println("⚙️ 正在校验发布平台开关...");

        if ("true".equalsIgnoreCase(config.getProperty("platform.juejin.enabled"))) {
            publishers.add(new JuejinPublisher());
            System.out.println("  [✅] 已开启 -> juejin");
        } else {
            System.out.println("  [⏸️] 未开启 -> juejin");
        }

        if ("true".equalsIgnoreCase(config.getProperty("platform.csdn.enabled"))) {
            publishers.add(new CsdnPublisher());
            System.out.println("  [✅] 已开启 -> csdn");
        } else {
            System.out.println("  [⏸️] 未开启 -> csdn");
        }

        if ("true".equalsIgnoreCase(config.getProperty("platform.zhihu.enabled"))) {
            publishers.add(new ZhihuPublisher());
            System.out.println("  [✅] 已开启 -> zhihu");
        } else {
            System.out.println("  [⏸️] 未开启 -> zhihu");
        }

        if ("true".equalsIgnoreCase(config.getProperty("platform.codefather.enabled"))) {
            publishers.add(new CodeFatherPublisher());
            System.out.println("  [✅] 已开启 -> codefather");
        } else {
            System.out.println("  [⏸️] 未开启 -> codefather");
        }

        if ("true".equalsIgnoreCase(config.getProperty("platform.yuque.enabled"))) {
            publishers.add(new YuquePublisher());
            System.out.println("  [✅] 已开启 -> yuque");
        } else {
            System.out.println("  [⏸️] 未开启 -> yuque");
        }

        System.out.println("💡 提示: 如果上述开关与你的 config.properties 不符，请在 IDEA 右侧 Maven 栏点击 [Reload] 或点击顶部 [Build -> Rebuild Project]");
        return publishers;
    }
}