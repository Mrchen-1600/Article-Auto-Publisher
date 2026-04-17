package com.mrchen;

import com.microsoft.playwright.FileChooser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Keyboard;
import java.nio.file.Paths;
import java.util.Properties;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class CsdnPublisher implements Publisher {
    @Override
    public String getName() { return "CSDN"; }

    @Override
    public void publish(Page page, Article article, Properties config) throws Exception {
        String url = config.getProperty("platform.csdn.url", "https://editor.csdn.net/md/");
        System.out.println("  -> 🪂 导航至 CSDN MD 编辑器: " + url);
        page.navigate(url);

        System.out.println("  -> ⏳ 正在检测登录状态并等待编辑器加载 (倒计时 60 秒)...");
        try {
            page.waitForSelector(".article-bar__title, input[placeholder*='标题']", new Page.WaitForSelectorOptions().setTimeout(60000));
            System.out.println("  -> ✅ CSDN 编辑器页面加载完毕！");
        } catch (Exception e) {
            throw new Exception("等待 CSDN 编辑器加载超时！可能是您未能及时完成登录，或者网络存在波动。", e);
        }

        page.waitForTimeout(2000);

        // 1. 检测并关闭可能的弹窗
        try {
            Locator closeBtn = page.locator("button.modal__close-button[aria-label='关闭']").first();
            if (closeBtn.isVisible()) {
                System.out.println("  -> ❌ 检测到弹窗，正在关闭...");
                closeBtn.click();
                page.waitForTimeout(1000);
            }
        } catch (Exception e) {
            // 没有弹窗，正常继续
        }

        // 2. 清空并填入标题
        System.out.println("  -> 📝 填写文章标题");
        Locator titleLocator = page.locator(".article-bar__title, input[placeholder*='标题']").first();
        titleLocator.click();
        page.keyboard().press("Control+A");
        page.keyboard().press("Meta+A");
        page.keyboard().press("Backspace");
        page.waitForTimeout(500);
        titleLocator.fill(article.title);

        // 3. 清空并填入正文
        System.out.println("  -> 📝 清除默认内容并填充 Markdown 正文");
        Locator editorLocator = page.locator(".editor__inner, .monaco-editor").first();
        editorLocator.click();
        page.waitForTimeout(500);

        page.keyboard().press("Control+A");
        page.keyboard().press("Meta+A");
        page.keyboard().press("Backspace");
        page.waitForTimeout(500);

        System.out.println("  -> 📥 正在模拟剪贴板粘贴写入正文，保护原格式...");
        String normalizedContent = article.content.replace("\r\n", "\n");
        page.evaluate("text => {\n" +
                "  let target = document.activeElement;\n" +
                "  if (!target || target.tagName !== 'TEXTAREA') {\n" +
                "      target = document.querySelector('.monaco-editor textarea') || document.activeElement;\n" +
                "  }\n" +
                "  const dataTransfer = new DataTransfer();\n" +
                "  dataTransfer.setData('text/plain', text);\n" +
                "  const event = new ClipboardEvent('paste', {\n" +
                "    clipboardData: dataTransfer,\n" +
                "    bubbles: true,\n" +
                "    cancelable: true\n" +
                "  });\n" +
                "  target.dispatchEvent(event);\n" +
                "}", normalizedContent);
        page.waitForTimeout(3000);

        // 4. 点击右下角"发布文章"按钮调出主弹窗
        System.out.println("  -> ⚙️ 调出发布面板");
        page.locator("button.btn-publish").first().click();
        page.waitForSelector("text=添加文章标签", new Page.WaitForSelectorOptions().setTimeout(10000));
        page.waitForTimeout(1000);

        // ==========================================
        // 4. 文章标签填写
        // ==========================================
        try {
            if (article.csdnTags != null && !article.csdnTags.isEmpty()) {
                System.out.println("  -> 🏷️ 处理 CSDN 标签");
                String exactSvgPath = "M19,6.41L17.59,5L12,10.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L12,13.41L17.59,19L19,17.59L13.41,12L19,6.41Z";

                System.out.println("  -> 🧹 正在清空已存在的历史标签...");
                try {
                    Locator tagCloseSvgs = page.locator("i.el-tag__close.el-icon-close");
                    int maxClears = 10;
                    while (tagCloseSvgs.count() > 0 && maxClears > 0) {
                        tagCloseSvgs.first().click();
                        page.waitForTimeout(400);
                        maxClears--;
                    }
                } catch (Exception e) {
                    System.err.println("  -> [提示] 清理历史标签: " + e.getMessage());
                }

                Locator addTagBtn = page.locator("button.tag__btn-tag").first();
                if (addTagBtn.isVisible()) {
                    addTagBtn.click(new Locator.ClickOptions().setForce(true));
                    System.out.println("  -> ✅ 已点击'添加文章标签'按钮，等待输入框出现...");
                    page.waitForTimeout(2000);

                    Locator tagInput = page.locator("input.el-input__inner[placeholder*='请输入文字搜索']").first();
                    try {
                        tagInput.waitFor(new Locator.WaitForOptions().setTimeout(10000));
                        System.out.println("  -> ✅ 标签输入框已定位到！");
                    } catch (Exception e) {
                        System.err.println("  -> ⚠️ 精确选择器未匹配，尝试备用选择器...");
                        tagInput = page.locator("input.el-input__inner").last();
                        tagInput.waitFor(new Locator.WaitForOptions().setTimeout(5000));
                        System.out.println("  -> ✅ 备用选择器匹配成功！");
                    }
                    tagInput.click();
                    page.waitForTimeout(500);

                        for (int i = 0; i < Math.min(article.csdnTags.size(), 5); i++) {
                            String tag = article.csdnTags.get(i);

                            tagInput.click();
                            page.keyboard().press("Control+A");
                            page.keyboard().press("Meta+A");
                            page.keyboard().press("Backspace");
                            page.waitForTimeout(200);

                            page.keyboard().type(tag, new Keyboard.TypeOptions().setDelay(50));
                            page.waitForTimeout(800);
                            page.keyboard().press("Enter");
                            page.waitForTimeout(800);
                        }

                        System.out.println("  -> 🔙 标签添加完毕，关闭二级弹窗...");
                        Locator dialogCloseSvgs = page.locator("button svg:has(path[d='" + exactSvgPath + "']):visible, .el-dialog__header svg:has(path[d='" + exactSvgPath + "']):visible");

                        if (dialogCloseSvgs.count() > 0) {
                            dialogCloseSvgs.last().click();
                        } else {
                            page.locator("text=文章摘要").first().click(new Locator.ClickOptions().setForce(true));
                        }
                        page.waitForTimeout(1500);
                    }
                }
            } catch (Exception e) {
            System.err.println("  -> [警告] 标签填写异常: " + e.getMessage());
        }

        // ==========================================
        // 6. 文章封面上传
        // ==========================================
        if (article.coverPath == null || article.coverPath.trim().isEmpty()) {
            throw new Exception("❌ 严重错误，发布中止：缺少文章封面图！根据您的要求，必须提供封面图才能发布文章。请在配置或 Markdown FrontMatter 中提供图片路径。");
        }

        String finalCoverPath = ensureImageSizeUnderLimit(article.coverPath, 5 * 1024 * 1024);

        try {
            System.out.println("  -> 🖼️ 准备上传封面图: " + finalCoverPath);

            // 检测是否已有封面图，有则先删除（封面图右上角小叉）
            try {
                Locator coverPreview = page.locator("div.preview-box.hasImg").first();
                if (coverPreview.count() > 0) {
                    System.out.println("  -> 🗑️ 检测到已有封面图，先删除...");
                    // 先 hover 到封面预览区域，让小叉按钮显示出来
                    coverPreview.hover();
                    page.waitForTimeout(500);
                    // 点击封面图右上角的删除小叉
                    page.locator("div.preview-box.hasImg a.btn-remove-coverimg").first().click(new Locator.ClickOptions().setForce(true));
                    page.waitForTimeout(1000);
                }
            } catch (Exception e) {
                // 无已有封面，正常继续
            }

            // 点击"从本地上传"按钮
            FileChooser fileChooser = page.waitForFileChooser(new Page.WaitForFileChooserOptions().setTimeout(8000), () -> {
                page.locator("button.upload-img-box").first().click();
            });
            fileChooser.setFiles(Paths.get(finalCoverPath));

            // 等待图片编辑裁剪弹窗出现，点击"确认上传"
            try {
                System.out.println("  -> ⏳ 正在等待图片编辑弹窗并点击确认上传...");
                page.waitForTimeout(2000);
                Locator confirmBtn = page.locator("div.vicp-operate-btn:has-text('确认上传')").first();
                confirmBtn.waitFor(new Locator.WaitForOptions().setTimeout(8000));
                confirmBtn.click(new Locator.ClickOptions().setForce(true));
                System.out.println("  -> ✅ 成功点击'确认上传'按钮！");
            } catch (Exception e) {
                System.out.println("  -> ⚠️ '确认上传'交互跳过: " + e.getMessage());
            }

            System.out.println("  -> ⏳ 等待封面图上传至服务器并完成回显...");
            page.waitForTimeout(5000);
            System.out.println("  -> ✅ 封面图流程执行完毕。");

        } catch (Exception e) {
            throw new Exception("❌ 封面图上传失败！请检查图片路径 (" + finalCoverPath + ") 是否正确！", e);
        }

        // ==========================================
        // 7. 摘要
        // ==========================================
        try {
            System.out.println("  -> 📄 填写摘要");
            String safeSummary = article.summary;
            if (safeSummary != null && safeSummary.length() > 200) {
                safeSummary = safeSummary.substring(0, 200);
            }
            Locator summaryLocator = page.locator("textarea[placeholder*='展现列表'], textarea[placeholder*='摘要']").first();
            if (summaryLocator.isVisible()) {
                summaryLocator.click();
                page.keyboard().press("Control+A");
                page.keyboard().press("Backspace");
                summaryLocator.fill(safeSummary != null ? safeSummary : "");
            } else {
                Locator fallback = page.locator("textarea").first();
                fallback.click();
                page.keyboard().press("Control+A");
                page.keyboard().press("Backspace");
                fallback.fill(safeSummary != null ? safeSummary : "");
            }
        } catch (Exception e) {
            System.err.println("  -> [警告] 摘要填写异常: " + e.getMessage());
        }

        // ==========================================
        // 8. 分类专栏
        // ==========================================
        try {
            String column = config.getProperty("platform.csdn.column");
            if (column != null && !column.trim().isEmpty()) {
                System.out.println("  -> 📚 勾选分类专栏: " + column);
                Locator columnLabel = page.locator("label:has-text('" + column + "')").first();
                if (columnLabel.isVisible()) {
                    columnLabel.click();
                }
            }
        } catch (Exception e) {
            System.err.println("  -> [警告] 专栏勾选异常: " + e.getMessage());
        }

        // ==========================================
        // 9. 文章类型 (原创/转载/翻译)
        // ==========================================
        try {
            String articleType = config.getProperty("platform.csdn.is_original", "原创").trim();
            System.out.println("  -> 📑 设定文章类型为: " + articleType);

            if ("原创".equals(articleType)) {
                page.locator("label[for='original']").first().click();
                page.waitForTimeout(500);
            } else if ("转载".equals(articleType)) {
                page.locator("label[for='repost']").first().click();
                page.waitForTimeout(500);

                String originalUrl = config.getProperty("platform.csdn.original_url");
                if (originalUrl == null || originalUrl.trim().isEmpty()) {
                    throw new Exception("由于您将 CSDN 文章类型配置为【转载】，必须在 config.properties 中提供 platform.csdn.original_url 原文链接！");
                }
                System.out.println("  -> 🔗 填写原文链接: " + originalUrl);
                page.locator("input.text-originallink, input[placeholder*='原文链接']").first().fill(originalUrl.trim());
            } else if ("翻译".equals(articleType)) {
                page.locator("label[for='translated']").first().click();
                page.waitForTimeout(500);

                String originalUrl = config.getProperty("platform.csdn.original_url");
                if (originalUrl == null || originalUrl.trim().isEmpty()) {
                    throw new Exception("由于您将 CSDN 文章类型配置为【翻译】，必须在 config.properties 中提供 platform.csdn.original_url 原文链接！");
                }
                System.out.println("  -> 🔗 填写原文链接: " + originalUrl);
                page.locator("input.text-originallink, input[placeholder*='原文链接']").first().fill(originalUrl.trim());
            }

            // 10. 创作声明选择
            String originalIntro = config.getProperty("platform.csdn.original_intro", "无声明");
            if (!"无声明".equals(originalIntro)) {
                System.out.println("  -> ✍️ 选择创作声明: " + originalIntro);
                Locator statementDropdown = page.locator("i.el-select__caret.el-input__icon.el-icon-arrow-up").first();
                if (statementDropdown.isVisible()) {
                    statementDropdown.click();
                    page.waitForTimeout(500);
                    page.locator("li.el-select-dropdown__item:has-text('" + originalIntro + "')").first().click();
                }
            }
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("必须在 config.properties 中提供")) {
                throw e;
            }
            System.err.println("  -> [警告] 文章类型/创作声明设定异常: " + e.getMessage());
        }

        // ==========================================
        // 11. 可见范围
        // ==========================================
        try {
            String visibleRange = config.getProperty("platform.csdn.visible_range", "全部可见");
            System.out.println("  -> 👁️ 设定可见范围: " + visibleRange);
            String forValue = "public";
            if ("仅我可见".equals(visibleRange)) forValue = "private";
            else if ("粉丝可见".equals(visibleRange)) forValue = "needfans";
            else if ("VIP可见".equals(visibleRange)) forValue = "needvip";
            page.locator("label[for='" + forValue + "']").first().click();
        } catch (Exception e) {
            System.err.println("  -> [警告] 可见范围设定异常: " + e.getMessage());
        }

        // ==========================================
        // 12. 最终点击发布
        // ==========================================
        System.out.println("  -> ⏳ 等待所有表单校验状态刷新...");
        page.waitForTimeout(3000);

        try {
            System.out.println("  -> 🎯 正在定位并点击最终发布按钮...");
            Locator finalPublishBtn = page.locator("button.btn-b-red").first();
            finalPublishBtn.scrollIntoViewIfNeeded();
            finalPublishBtn.click(new Locator.ClickOptions().setForce(true));
            System.out.println("  -> ✅ 成功点击最终发布按钮！");
        } catch (Exception e) {
            throw new Exception("定位最终 CSDN 发布按钮发生崩溃", e);
        }

        System.out.println("  -> ⏳ 给服务器留出充足的响应缓冲时间 (10秒)...");
        page.waitForTimeout(10000);
        System.out.println("  -> ✅ CSDN 发布流程执行完毕！");
    }

    private String ensureImageSizeUnderLimit(String imagePath, long maxBytes) throws Exception {
        File file = new File(imagePath);
        if (!file.exists()) {
            throw new Exception("封面图片不存在: " + imagePath);
        }
        if (file.length() <= maxBytes) {
            return imagePath;
        }

        System.out.println(String.format("  -> 🗜️ 发现封面图片大小超过限制 (当前 %.2f MB)，正在进行自动等比压缩...", file.length() / 1024.0 / 1024.0));
        BufferedImage originalImage = ImageIO.read(file);
        if (originalImage == null) {
            throw new Exception("无法读取图片文件，可能格式不受支持或已损坏: " + imagePath);
        }

        double scale = 0.9;
        File tempFile = File.createTempFile("csdn_compressed_cover_", ".jpg");
        tempFile.deleteOnExit();

        while (scale > 0.1) {
            int newWidth = (int) (originalImage.getWidth() * scale);
            int newHeight = (int) (originalImage.getHeight() * scale);
            BufferedImage resizedImage = new BufferedImage(newWidth, newHeight, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2d = resizedImage.createGraphics();
            g2d.drawImage(originalImage, 0, 0, newWidth, newHeight, java.awt.Color.WHITE, null);
            g2d.dispose();
            ImageIO.write(resizedImage, "jpg", tempFile);
            if (tempFile.length() <= maxBytes) {
                break;
            }
            scale -= 0.1;
        }

        if (tempFile.length() > maxBytes) {
            throw new Exception("图片压缩到了极限比例后依然超过 5MB，请您手动预处理该图片！");
        }

        System.out.println(String.format("  -> ✅ 图片自动压缩完成，新大小: %.2f MB", tempFile.length() / 1024.0 / 1024.0));
        return tempFile.getAbsolutePath();
    }
}
