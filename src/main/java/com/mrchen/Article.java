package com.mrchen;

import java.util.ArrayList;
import java.util.List;

/**
 * ClassName: Article
 * Package: com.mrchen
 *
 * @Author Mrchen
 */
public class Article {
    public String title = "";
    public String content = "";
    public String summary = "";
    public String coverPath = "";     // 本地封面图片的路径
    public String mdFilePath = "";    // Markdown 文件的绝对路径（供知乎等导入使用）

    // 全局默认兜底
    public String defaultCategory = "后端";
    public String defaultTags = "后端";

    // --- 掘金特有 ---
    public String juejinCategory = "";
    public List<String> juejinTags = new ArrayList<>();

    // --- CSDN特有 ---
    public List<String> csdnTags = new ArrayList<>();

    // --- 知乎特有 ---
    public List<String> zhihuTopics = new ArrayList<>();

    // --- 编程导航特有 ---
    public List<String> codefatherTags = new ArrayList<>();
    public List<String> codefatherRequiredTags = new ArrayList<>();  // 必须添加的标签（在配置中指定，用于参加某些特殊活动）
}