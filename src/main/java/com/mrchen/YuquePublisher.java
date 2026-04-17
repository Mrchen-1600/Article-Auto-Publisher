package com.mrchen;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;

public class YuquePublisher implements Publisher {
    @Override
    public String getName() { return "语雀"; }

    @Override
    public void publish(Page page, Article article, Properties config) throws Exception {
        String url = config.getProperty("platform.yuque.url");
        if (url == null || url.trim().isEmpty()) {
            throw new Exception("未配置 platform.yuque.url，由于语雀强依赖知识库链接，无法继续执行！");
        }

        // 获取系统信息，用于判断快捷键修饰键
        String os = System.getProperty("os.name").toLowerCase();
        boolean isMac = os.contains("mac");

        // 1. 导航至知识库页面
        System.out.println("  -> 🪂 导航至语雀知识库: " + url);
        page.navigate(url);
        page.waitForTimeout(3000);

        // 2. 展开左侧菜单栏
        System.out.println("  -> 📂 展开左侧菜单栏");
        page.locator("span.ReaderLayout-module_pinIconWrapper_pv\\+O4").first().click();
        page.waitForTimeout(1000);

        // 3. 点击左上角"+"按钮，弹出新建菜单
        System.out.println("  -> 📄 新建语雀文档");
        page.locator("svg[data-name='Add']").first().click();
        page.waitForTimeout(1000);

        // 选择"文档"选项，创建空白文档
        page.locator("text=文档").last().click();
        page.waitForTimeout(1000); // 等待新文档编辑器完全加载

        // 4. 填写标题 全选清空可能已经存在的内容再进行内容输入
        System.out.println("  -> ✏️ 填写标题");
        Locator titleInput = page.locator("textarea.lake-title").first();
        titleInput.click();
        page.keyboard().press("Control+a");
        page.keyboard().press("Backspace");
        titleInput.fill(article.title);
        page.waitForTimeout(500);

        // 5. 填写正文及组装内容
        System.out.println("  -> 📝 切换至正文区域开始排版...");

        // 在标题处按下 Enter 键，光标会自动跳转到正文区域
        page.keyboard().press("Enter");
        page.waitForTimeout(800);

        // 清空可能存在的默认空行
        page.keyboard().press("Control+a");
        page.keyboard().press("Backspace");
        page.waitForTimeout(300);

        // 授予当前页面读写剪贴板权限（
        page.context().grantPermissions(Arrays.asList("clipboard-read", "clipboard-write"));

        // 5.1 插入摘要
        System.out.println("  -> 📝 写入 AI 摘要...");
        page.keyboard().insertText("摘要:");
        // 将 summary 属性写入剪贴板并粘贴
        String summaryText = (article.summary != null) ? article.summary : "（无摘要）";
        page.evaluate("async (text) => await navigator.clipboard.writeText(text)", summaryText);
        if (isMac) page.keyboard().press("Meta+v"); else page.keyboard().press("Control+v");
        page.waitForTimeout(500); // 等待摘要粘贴完毕

        // 5.2 插入封面图
        System.out.println("  -> 🖼️ 写入封面图...");
        page.keyboard().press("Enter");
        page.keyboard().press("Enter");
        page.keyboard().insertText("封面图:");
        page.keyboard().press("Enter");

        if (article.coverPath != null && !article.coverPath.isEmpty()) {
            try {
                File imgFile = new File(article.coverPath);
                if (imgFile.exists() && imgFile.isFile()) {
                    // 1. 读取本地图片文件并转为 Base64 编码
                    byte[] fileContent = Files.readAllBytes(imgFile.toPath());
                    String base64Encoded = Base64.getEncoder().encodeToString(fileContent);

                    // 2. 判断 MIME 类型
                    String mimeType = "image/png";
                    String lowerPath = article.coverPath.toLowerCase();
                    if (lowerPath.endsWith(".jpg") || lowerPath.endsWith(".jpeg")) mimeType = "image/jpeg";
                    else if (lowerPath.endsWith(".webp")) mimeType = "image/webp";

                    String dataUri = "data:" + mimeType + ";base64," + base64Encoded;

                    // 3. 将 Base64 转为 Blob，并且通过 Canvas 强转为 PNG（因为部分浏览器剪贴板 API 严格拒收 JPG 等格式）
                    String jsScript = "async (uri) => {\n" +
                            "  const response = await fetch(uri);\n" +
                            "  let blob = await response.blob();\n" +
                            "  if (blob.type !== 'image/png') {\n" +
                            "      const bitmap = await createImageBitmap(blob);\n" +
                            "      const canvas = document.createElement('canvas');\n" +
                            "      canvas.width = bitmap.width;\n" +
                            "      canvas.height = bitmap.height;\n" +
                            "      const ctx = canvas.getContext('2d');\n" +
                            "      ctx.drawImage(bitmap, 0, 0);\n" +
                            "      blob = await new Promise(resolve => canvas.toBlob(resolve, 'image/png'));\n" +
                            "  }\n" +
                            "  await navigator.clipboard.write([\n" +
                            "    new ClipboardItem({ 'image/png': blob })\n" +
                            "  ]);\n" +
                            "}";

                    page.evaluate(jsScript, dataUri);

                    // 5. 模拟粘贴动作
                    System.out.println("  -> 📋 粘贴本地图片中...");
                    if (isMac) page.keyboard().press("Meta+v"); else page.keyboard().press("Control+v");

                    // 语雀接收到剪贴板图片后，会发起网络请求上传到其云端服务器，这需要较长时间
                    page.waitForTimeout(8000);
                } else {
                    System.out.println("  -> ⚠️ 找不到本地图片文件：" + article.coverPath);
                }
            } catch (Exception e) {
                System.out.println("  -> ⚠️ 本地封面图读取或粘贴失败：" + e.getMessage());
            }
        }

        // 5.3 粘贴真正的文章内容
        System.out.println("  -> 📋 粘贴完整正文内容...");
        page.keyboard().press("Enter");

        page.evaluate("async (text) => await navigator.clipboard.writeText(text)", article.content);
        if (isMac) {
            page.keyboard().press("Meta+v");
        } else {
            page.keyboard().press("Control+v");
        }

        // 6. 检测 Markdown 转换弹窗
        try {
            System.out.println("  -> 🔍 检测 Markdown 转换弹窗...");
            // 使用精确文本匹配
            Locator convertBtn = page.locator("text='立即转换'").first();
            // 等待最多 5 秒钟
            convertBtn.waitFor(new Locator.WaitForOptions().setTimeout(5000));
            // 使用 setForce(true) 强制点击，无视前端框架的弹窗浮层和动画拦截
            convertBtn.click(new Locator.ClickOptions().setForce(true));
            System.out.println("  -> ✅ 已成功点击【立即转换】按钮");
            // 点击后，语雀解析大段 Markdown 需要一点时间，留出 3 秒钟渲染时间
            page.waitForTimeout(3000);

        } catch (Exception e) {
            System.out.println("  -> ℹ️ 未检测到转换弹窗或发生异常 (将在 2 秒后继续): " + e.getMessage());
            page.waitForTimeout(2000);
        }

        // 7. Ctrl+S 保存文档
        System.out.println("  -> ⏳ 保存文档...");
        if (isMac) {
            page.keyboard().press("Meta+s");
        } else {
            page.keyboard().press("Control+s");
        }

        // 给语雀保存留出充分时间
        page.waitForTimeout(4000);
    }
}