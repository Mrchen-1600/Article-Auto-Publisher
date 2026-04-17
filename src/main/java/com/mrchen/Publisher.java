package com.mrchen;
import com.microsoft.playwright.Page;
import java.util.Properties;

/**
 * ClassName: Publisher
 * Package: com.mrchen
 *
 * @Author Mrchen
 */
public interface Publisher {
    /**
     * 获取平台名称
     */
    String getName();

    /**
     * 执行发布逻辑
     * @param page Playwright 的页面对象
     * @param article 待发布的文章实体
     * @param config 全局与平台的配置文件属性
     * @throws Exception 抛出异常由上层统一捕获截图
     */
    void publish(Page page, Article article, Properties config) throws Exception;
}