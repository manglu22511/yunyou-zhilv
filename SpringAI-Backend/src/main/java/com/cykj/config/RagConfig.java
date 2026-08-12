package com.cykj.config;

import jakarta.annotation.PostConstruct;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.core.io.Resource;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.List;
import java.util.Set;

/**
 * @BelongsProject: SpringAI-Backend
 * @BelongsPackage: com.cykj.config
 * @Author: 蔡子航
 * @CreateTime: 2026-07-16 15:29
 * @Description: Rag配置类，用于初始化RAG知识库
 * @Version: 1.0
 */
@Configuration
public class RagConfig {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Value("classpath:travel.txt")
    private Resource knowledgeBaseResource;
    @Autowired
    private RedisVectorStore vectorStore;

    /**
     * 初始化RAG知识库
     * 在Spring容器启动后自动执行，将旅行知识文档加载到Redis向量数据库中
     * 如果Redis中已存在相关数据，则跳过初始化，避免重复加载
     */
    @PostConstruct
    public void RagConfig() {
        // 检查Redis中是否已存在travel相关的向量数据
        Set<String> keys = redisTemplate.keys("travel:*");
        if (!keys.isEmpty()) {
            System.out.println("数据已存入redis向量数据库中，跳过该流程！");
            return;
        }
        try {
            System.out.println("数据不存在，开始初始化向量数据库！");
            // 读取知识库文本文件
            TextReader textReader = new TextReader(knowledgeBaseResource);
            List<Document> documents = textReader.get();
            System.out.println("读取到" + documents.size() + "个文档");
            // 使用TokenTextSplitter将文档分割为较小的文档块，便于向量检索
            TokenTextSplitter tokenTextSplitter = new TokenTextSplitter();
            List<Document> apply = tokenTextSplitter.apply(documents);
            System.out.println("分割为" + apply.size() + "个 文档块");
            // 将文档块存入Redis向量数据库
            vectorStore.add(apply);
            System.out.println("知识库已加载进入redis向量数据库");
        } catch (Exception e) {
            System.err.println("X 加载知识库失败：" + e.getMessage());
            throw new RuntimeException(e);
        }

    }
}