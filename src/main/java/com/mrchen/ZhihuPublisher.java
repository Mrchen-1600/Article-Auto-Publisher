package com.mrchen;

import com.microsoft.playwright.FileChooser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

public class ZhihuPublisher implements Publisher {
    @Override
    public String getName() { return "知乎"; }

    @Override
    public void publish(Page page, Article article, Properties config) throws Exception {
        String url = config.getProperty("platform.zhihu.url", "https://zhuanlan.zhihu.com/write");
        System.out.println("  -> 🪂 导航至知乎专栏: " + url);
        page.navigate(url);
        page.waitForTimeout(6000);

        // 1. 标题填写
        page.locator("textarea[placeholder*='请输入标题']").fill(article.title);

        // 2. MD 文档导入，采用官方提供的导入文档功能
        System.out.println("  -> 📝 准备导入本地 Markdown 文档...");
        Path tempMdFile = null;
        try {
            // 将文章内容写入临时 MD 文件以供上传
            tempMdFile = Files.createTempFile("zhihu_article_temp_", ".md");
            Files.writeString(tempMdFile, article.content);

            // 点击工具栏"导入"按钮
            page.locator("button[aria-label='导入']").first().click();
            page.waitForTimeout(1000);

            // 点击"导入文档 (MD/Doc)"
            page.locator("button[aria-label='导入文档']").first().click();
            page.waitForTimeout(1000);

            // 监听文件选择器并点击上传区域
            FileChooser fileChooser = page.waitForFileChooser(() -> {
                page.locator("text=点击选择本地文档或拖动文件到窗口上传").first().click();
            });
            fileChooser.setFiles(tempMdFile);

            System.out.println("  -> ⏳ 文件上传解析中，由于包含压缩流程，此处等待稍久...");
            // 预留足够长的解析等待时间
            page.waitForTimeout(10000);

        } catch (Exception e) {
            System.err.println("  -> [警告] 知乎文档导入阶段出现异常: " + e.getMessage());
        } finally {
            // 清理临时文件
            if (tempMdFile != null) {
                Files.deleteIfExists(tempMdFile);
            }
        }

        // 3. 元数据配置 (封面、话题、声明)
        System.out.println("  -> ⚙️ 填写发布元数据");
        try {
            // 封面上传 (直接定位到 input[type=file])
            if (article.coverPath != null && !article.coverPath.isEmpty()) {
                System.out.println("  -> 🖼️ 上传封面图");
                page.setInputFiles("label.UploadPicture-wrapper input[type='file']", Paths.get(article.coverPath));
                page.waitForTimeout(3000);
            }

            // 话题填写 (限制最多3个)
            if (article.zhihuTopics != null && !article.zhihuTopics.isEmpty()) {
                System.out.println("  -> 🏷️ 绑定知乎话题");
                int limit = Math.min(article.zhihuTopics.size(), 3);
                for (int i = 0; i < limit; i++) {
                    String topic = article.zhihuTopics.get(i);

                    // 点击"添加话题"按钮
                    page.locator("button:has-text('添加话题')").first().click();
                    page.waitForTimeout(1500);

                    // 点击弹出的"搜索话题"输入框，获得焦点
                    Locator topicInput = page.locator("input[placeholder='搜索话题...']").first();
                    topicInput.click();
                    page.waitForTimeout(500);

                    // 使用 type 逐字输入，触发完整的 keydown/keypress/input/keyup 事件链，确保联想搜索正常触发
                    page.keyboard().type(topic);
                    page.waitForTimeout(2500); // 等待话题联想接口返回并渲染下拉列表

                    // 在下拉列表中定位匹配的话题建议按钮并点击
                    Locator suggestion = page.locator("button.css-gfrh4c:has-text('" + topic + "')").first();
                    if (suggestion.isVisible()) {
                        suggestion.click();
                    } else {
                        // 备用：尝试更宽泛的按钮匹配（CSS 类名可能随版本变化）
                        Locator fallbackBtn = page.locator("button:has-text('" + topic + "')").last();
                        if (fallbackBtn.isVisible()) {
                            fallbackBtn.click();
                        } else {
                            System.err.println("  -> [警告] 未找到话题: " + topic + "，跳过");
                            page.keyboard().press("Escape");
                        }
                    }
                    page.waitForTimeout(1000);
                }
            }

            // 创作声明
            String originalIntro = config.getProperty("platform.zhihu.original_intro", "无声明");
            if (!"无声明".equals(originalIntro)) {
                System.out.println("  -> ✍️ 配置知乎创作声明");
                // 依据 role=combobox 和默认文本定位下拉框
                Locator statementDropdown = page.locator("button[role='combobox']:has-text('无声明')").first();
                if (statementDropdown.isVisible()) {
                    statementDropdown.click();
                    page.waitForTimeout(1000);
                    // 点击下拉框中对应的声明选项
                    page.locator("text=" + originalIntro).last().click();
                }
            }
        } catch (Exception e) {
            System.err.println("  -> [警告] 知乎元数据填写时发生异常: " + e.getMessage());
        }

        // 4. 执行最终发布
        System.out.println("  -> ⏳ 执行最终发布...");
        try {
            // 定位页面底部的发布按钮
            page.locator("button:has-text('发布')").last().click();
        } catch (Exception e) {
            throw new Exception("知乎最终发布点击失败", e);
        }

        // 留出时间给发布请求响应跳转
        page.waitForTimeout(5000);
    }
}