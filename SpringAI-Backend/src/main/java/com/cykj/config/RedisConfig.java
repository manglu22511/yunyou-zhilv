package com.cykj.config;

import com.alibaba.fastjson.support.spring.FastJsonRedisSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * @BelongsProject: SpringAI-Backend
 * @BelongsPackage: com.cykj.config
 * @Author: 蔡子航
 * @CreateTime: 2026-07-10 15:29
 * @Description: Redis配置类，用于配置Redis连接工厂和Redis模板
 * @Version: 1.0
 */
@Configuration
public class RedisConfig {
    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory build) {
        RedisTemplate<String, Object> redisTemplate = new RedisTemplate<String, Object>();
        redisTemplate.setConnectionFactory(build);

        // 创建FastJson序列化器，用于将Java对象序列化为JSON字符串存储到Redis中
        // 相比默认的JDK序列化，FastJson序列化后的数据更小、可读性更好、性能更高
        FastJsonRedisSerializer<String> stringFastJsonRedisSerializer = new FastJsonRedisSerializer<>(String.class);
        // 设置Value的序列化器：Redis中存储的value值会以JSON格式进行序列化和反序列化
        redisTemplate.setValueSerializer(stringFastJsonRedisSerializer);

        // 创建字符串序列化器，专门用于处理String类型的key
        StringRedisSerializer stringRedisSerializer = new StringRedisSerializer();
        // 设置Key的序列化器：确保key以纯文本字符串形式存储，避免乱码问题
        redisTemplate.setKeySerializer(stringRedisSerializer);

        // 配置Hash数据结构的序列化器（Hash是Redis中的键值对集合）
        // Hash的value同样使用FastJson序列化，支持复杂对象的存储
        redisTemplate.setHashValueSerializer(stringFastJsonRedisSerializer);
        // Hash的field（类似key）使用字符串序列化，保证字段名的可读性
        redisTemplate.setHashKeySerializer(stringRedisSerializer);

        // 启用Redis事务支持：允许在单个事务中执行多个Redis操作
        // 开启后可使用multi/exec/discard等事务命令，保证操作的原子性
        redisTemplate.setEnableTransactionSupport(true);

        // 执行属性设置后的初始化操作：检查必要属性是否已配置并完成模板初始化
        // 必须在所有序列化器和其他属性设置完成后调用，否则配置不会生效
        redisTemplate.afterPropertiesSet();

        return redisTemplate;
    }
}
