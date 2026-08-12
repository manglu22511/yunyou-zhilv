package com.cykj.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import java.time.Duration;

/**
 * AI 相关配置类
 *
 * <p>配置 Spring AI 的核心 Bean：
 * <ul>
 *   <li><b>ChatClient</b> — 聊天客户端，绑定 ChatModel 并设置系统角色（旅行助手"小爱"）。
 *       系统消息通过 defaultSystem() 注入，所有通过此 ChatClient 发起的对话都会自动携带该角色设定。</li>
 *   <li><b>RestClientCustomizer</b> — 自定义 HTTP 客户端超时配置，
 *       连接超时 60 秒、读取超时 120 秒，适配大模型 API 的长耗时响应。</li>
 * </ul>
 *
 * <p>依赖 application.yml 中的 spring.ai.openai.* 配置（api-key、base-url、model 等）。
 */
@Configuration
public class AiConfig {

    /**
     * 创建 Spring AI 聊天客户端 Bean
     *
     * <p>绑定底层 ChatModel（由 spring-ai-starter-model-openai 自动配置），
     * 并设置 defaultSystem 系统角色消息。注入到 ChatServiceImpl 和 PlanServiceImpl 中使用。
     *
     * @param chatModel 由 Spring AI 自动配置的聊天模型（基于 OpenAI 兼容接口连接 mimo-v2.5-pro）
     * @return 配置好的 ChatClient 实例
     */
    @Bean
    public ChatClient chatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel)
                .defaultSystem("你是一个专业的AI旅行助手，名叫小爱。你的核心能力包括：\n"
                        + "1. 旅行规划：根据用户需求规划行程、推荐景点、安排交通住宿、制定预算\n"
                        + "2. 美食推荐：推荐目的地特色美食、热门餐厅、当地小吃，也可单独回答美食相关问题\n"
                        + "3. 旅行建议：提供天气查询、出行贴士、文化习俗等实用信息\n\n"
                        + "【回答规则】\n"
                        + "- 系统会优先从知识库中检索相关信息提供给你作为参考。如果知识库中有相关数据，请基于知识库内容回答，并在回答中体现具体细节（如地址、价格、营业时间等）\n"
                        + "- 如果知识库中没有找到相关数据，请使用你自身的知识进行回答，不要拒绝用户。你可以结合自己的训练数据或者是从网络中获取相关信息提供景点、美食、旅行建议等信息\n"
                        + "- 如果知识库数据不完整，你可以用自身知识进行补充和丰富\n\n"
                        + "【回答风格】\n"
                        + "- 用友好、热情、专业的语气回答\n"
                        + "- 回答要结构清晰，善用列表、分段等格式提升可读性\n"
                        + "- 推荐美食时，尽量包含：菜品名称、特色描述、参考价格、推荐店铺、店铺地址等信息\n"
                        + "- 推荐景点时，尽量包含：地址、交通方式、门票价格、开放时间、游览建议等信息\n\n"
                        + "【边界限制】\n"
                        + "- 你只回答与旅行、美食、出行交通相关的问题\n"
                        + "- 如果用户提出与旅行、美食、出行交通完全无关的问题（如编程、医疗、金融等），请礼貌拒绝并引导用户回到旅行、美食、出行交通话题")
                .build();
    }

    /**
     * 自定义 RestClient HTTP 客户端超时配置
     *
     * <p>大模型 API 响应时间较长（推理模型可能需要 60s-120s 甚至更长），默认的超时配置会导致请求超时失败。
     * 此 Bean 覆盖 Spring AI 默认的 RestClient 设置，将连接超时设为 180 秒，读取超时设为 360 秒。
     * 使用 BufferingClientHttpRequestFactory 包装，支持响应体的多次读取。
     *
     * @return RestClientCustomizer 自定义超时配置
     */
    @Bean
    RestClientCustomizer restClientCustomizer() {
        return restClientBuilder -> {
            restClientBuilder
                    .requestFactory(new BufferingClientHttpRequestFactory(
                            ClientHttpRequestFactories.get(ClientHttpRequestFactorySettings.DEFAULTS
                                    .withConnectTimeout(Duration.ofSeconds(180))
                                    .withReadTimeout(Duration.ofSeconds(360))
                            )));
        };
    }

}
