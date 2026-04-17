package com.mrchen;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public class CodeFatherPublisher implements Publisher {
    @Override
    public String getName() { return "编程导航"; }

    @Override
    public void publish(Page page, Article article, Properties config) throws Exception {
        String url = config.getProperty("platform.codefather.url", "https://www.codefather.cn/add/passage");
        System.out.println("  -> 🪂 导航至编程导航: " + url);
        page.navigate(url);
        page.waitForTimeout(6000);

        // 标题 - 先清空再填充
        Locator titleInput = page.locator("input[placeholder*='标题']");
        titleInput.clear();
        titleInput.fill(article.title);
        page.waitForTimeout(500);

        // 富文本内容 - 先清空再填充
        page.locator(".bytemd-editor").first().click();
        page.keyboard().press("Control+a");
        page.keyboard().press("Delete");
        page.keyboard().insertText(article.content);
        page.waitForTimeout(2000);

        // 第一步：点右上角的"提交"按钮，展开右侧元数据字段
        System.out.println("  -> 📋 点右上角提交，展开元数据表单项...");
        try {
            Locator submitBtn = page.locator("button.ant-btn.ant-btn-primary:has-text('提 交')");
            submitBtn.scrollIntoViewIfNeeded();
            submitBtn.click();
            page.waitForTimeout(1000);

            // 处理确认弹窗
            Locator confirmBtn = page.locator("button:has-text('确认')");
            if (confirmBtn.isVisible()) {
                System.out.println("  -> ✅ 检测到确认弹窗，点击确认...");
                confirmBtn.click();
                page.waitForTimeout(2000);
            }
        } catch (Exception e) {
            throw new Exception("编程导航提交按钮点击失败: " + e.getMessage(), e);
        }

        // 第二步：填写元数据（摘要、封面、标签）
        try {
            System.out.println("  -> ⚙️ 填写编程导航元数据");

            // 描述/摘要 - 先清空再填充
            Locator summaryInput = page.locator("textarea#description");
            summaryInput.clear();
            summaryInput.fill(article.summary);
            page.waitForTimeout(500);

            // 封面 - 使用文件上传
            if (article.coverPath != null && !article.coverPath.isEmpty()) {
                page.locator("span.ant-upload input[type='file']").setInputFiles(Paths.get(article.coverPath));
                page.waitForTimeout(1500);
                // 处理裁剪框，点击 OK 确认
                Locator okBtn = page.locator("button:has-text('OK')").or(page.locator("button:has-text('确定')")).or(page.locator("button:has-text('确认')"));
                if (okBtn.isVisible()) {
                    System.out.println("  -> ✅ 检测到裁剪框，点击确认...");
                    okBtn.click();
                    page.waitForTimeout(1500);
                }
            }

            // 标签
            // 合并必须标签和AI标签：必须标签放前面，超出7个从最后删除
            List<String> finalTags = new ArrayList<>();
            if (article.codefatherRequiredTags != null && !article.codefatherRequiredTags.isEmpty()) {
                finalTags.addAll(article.codefatherRequiredTags);
            }
            if (article.codefatherTags != null && !article.codefatherTags.isEmpty()) {
                for (String tag : article.codefatherTags) {
                    if (!finalTags.contains(tag)) {
                        finalTags.add(tag);
                    }
                }
            }
            // 超过7个从最后开始删除
            while (finalTags.size() > 7) {
                finalTags.remove(finalTags.size() - 1);
            }
            System.out.println("  -> 🏷️ 最终标签（共 " + finalTags.size() + " 个）: " + finalTags);

            if (!finalTags.isEmpty()) {
                // 先清除已有标签
                Locator removeButtons = page.locator("span.ant-select-selection-item-remove");
                int existingTags = removeButtons.count();
                if (existingTags > 0) {
                    System.out.println("  -> 🗑️ 清除 " + existingTags + " 个已有标签...");
                    for (int i = 0; i < existingTags; i++) {
                        Locator removeBtn = page.locator("span.ant-select-selection-item-remove").first();
                        if (removeBtn.isVisible()) {
                            removeBtn.click();
                            page.waitForTimeout(300);
                        }
                    }
                }

                // 添加最终标签
                for (int i = 0; i < finalTags.size(); i++) {
                    if (i == 0) {
                        // 第一次需要点击激活下拉
                        page.locator("input#rc_select_0").click();
                        page.waitForTimeout(300);
                    }
                    // 输入标签
                    page.locator("input#rc_select_0").fill(finalTags.get(i));
                    page.waitForTimeout(500);
                    // 从下拉列表选择（点击匹配的选项）
                    Locator option = page.locator(".ant-select-dropdown div[role='option']:has-text('" + finalTags.get(i) + "')").first();
                    if (option.isVisible()) {
                        option.click();
                        page.waitForTimeout(300);
                    }
                    // 回车确认添加到列表
                    page.keyboard().press("Enter");
                    page.waitForTimeout(500);
                }
                // 点击标签区域上方的空白处关闭下拉列表
                Locator coverLabel = page.locator("label[title='封面']");
                if (coverLabel.isVisible()) {
                    // 获取封面前一行的位置，点击其上方空白
                    coverLabel.click();
                    page.waitForTimeout(300);
                }
            }
        } catch (Exception e) {
            System.err.println("  -> [警告] 编程导航属性填写异常: " + e.getMessage());
        }

        // 第三步：最终发布
        System.out.println("  -> ⏳ 执行最终发布...");
        try {
            Locator publishBtn = page.locator("button:has-text('发 布')");
            publishBtn.scrollIntoViewIfNeeded();
            publishBtn.click();
        } catch (Exception e) {
            throw new Exception("编程导航发布按钮点击失败", e);
        }
        page.waitForTimeout(5000);
    }
}