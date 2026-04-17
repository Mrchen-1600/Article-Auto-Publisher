package com.mrchen;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.nio.file.Paths;
import java.util.Properties;

public class JuejinPublisher implements Publisher {

    @Override
    public String getName() {
        return "掘金";
    }

    @Override
    public void publish(Page page, Article article, Properties config) throws Exception {
        String url = config.getProperty("platform.juejin.url", "[https://juejin.cn/editor/drafts/new](https://juejin.cn/editor/drafts/new)");
        System.out.println("  -> 🪂 导航至掘金创作者中心: " + url);
        page.navigate(url);

        // 1. 填写标题和正文
        page.waitForSelector(".title-input", new Page.WaitForSelectorOptions().setTimeout(60000));
        page.fill(".title-input", article.title);

        System.out.println("  -> 📝 填充 Markdown 正文");
        page.click(".bytemd-editor");
        page.keyboard().insertText(article.content);
        page.waitForTimeout(2000);

        // 2. 调出面板
        System.out.println("  -> ⚙️ 调出发布面板");
        page.click("button:has-text('发布')");
        page.waitForSelector("text=发布文章");
        page.waitForTimeout(1000);

        // 3. 选择分类
        if (article.juejinCategory != null && !article.juejinCategory.isEmpty()) {
            System.out.println("  -> 📂 智能选择分类: " + article.juejinCategory);
            try {
                page.click(".category-list > .item:has-text('" + article.juejinCategory + "')");
            } catch (Exception e) {
                System.err.println("  -> [警告] 分类选择失败: " + e.getMessage());
            }
        }

        // 4. 选择添加标签(带防重机制与数量限制)
        if (article.juejinTags != null && !article.juejinTags.isEmpty()) {
            System.out.println("  -> 🏷️ 开始填写标签...");
            Locator tagSelectContainer = page.locator("xpath=//*[contains(text(), '添加标签')]/parent::*//div[contains(@class, 'byte-select')]").first();

            int addedCount = 0;
            for (String tag : article.juejinTags) {
                String cleanTag = tag.trim();
                if (cleanTag.isEmpty()) continue;

                // 如果是相同词，强制拦截跳过
                if (cleanTag.equalsIgnoreCase(article.juejinCategory)) {
                    System.out.println("  -> ⚠️ 标签 [" + cleanTag + "] 与分类同名，已自动跳过！");
                    continue;
                }

                // 如果已经成功添加了1个标签，强制跳出循环
                if (addedCount >= 1) break;

                try {
                    tagSelectContainer.click(new Locator.ClickOptions().setForce(true));
                    page.waitForTimeout(500);
                    for (char c : cleanTag.toCharArray()) {
                        page.keyboard().type(String.valueOf(c));
                        page.waitForTimeout(100);
                    }
                    page.waitForTimeout(1500);
                    Locator option = page.locator(".byte-select-option").getByText(cleanTag, new Locator.GetByTextOptions().setExact(true)).first();
                    if (option.isVisible()) {
                        option.click();
                        System.out.println("    - ✅ 添加标签成功: " + cleanTag);
                        addedCount++;
                    } else {
                        page.keyboard().press("Enter");
                        addedCount++;
                    }
                    page.waitForTimeout(500);
                } catch (Exception e) {
                    System.err.println("  -> [警告] 标签 [" + cleanTag + "] 添加失败: " + e.getMessage());
                }
            }
        }

        // 5. 上传封面与填写摘要等其他非核心行为隔离
        try {
            if (article.coverPath != null && !article.coverPath.isEmpty()) {
                System.out.println("  -> 🖼️ 上传封面图: " + article.coverPath);
                page.setInputFiles("input[type='file']", Paths.get(article.coverPath));
                page.waitForTimeout(1000);
            }

            System.out.println("  -> 📄 填写 AI 生成摘要");
            page.waitForSelector("xpath=//*[contains(text(), '编辑摘要')]");
            Locator summaryInput = page.locator("xpath=//*[contains(text(), '编辑摘要')]/following::textarea[1]");
            summaryInput.click(new Locator.ClickOptions().setForce(true));
            summaryInput.fill(article.summary);

            // 处理收录至专栏
            String column = config.getProperty("platform.juejin.column");
            if (column != null && !column.trim().isEmpty()) {
                System.out.println("  -> 📚 尝试收录至专栏: " + column);
                // 这里是个下拉框，先点击呼出，再匹配
                Locator colSelect = page.locator("xpath=//*[contains(text(), '收录至专栏')]/parent::*//div[contains(@class, 'byte-select')]").first();
                if(colSelect.isVisible()){
                    colSelect.click(new Locator.ClickOptions().setForce(true));
                    page.waitForTimeout(1000);
                    page.locator(".byte-select-option").getByText(column).first().click(new Locator.ClickOptions().setForce(true));
                }
            }
        } catch (Exception e) {
            System.err.println("  -> [警告] 封面/摘要/专栏等非核心区域填写报错: " + e.getMessage());
        }

        System.out.println("  -> ⏳ 正在等待数据同步，执行最终发布...");
        page.waitForTimeout(3000);
        try {
            page.locator("button:has-text('确定并发布'), button:has-text('确认并发布')").first().click();
        } catch (Exception e) {
            throw new Exception("最终点击发布按钮失败", e);
        }
        page.waitForTimeout(5000);
    }
}