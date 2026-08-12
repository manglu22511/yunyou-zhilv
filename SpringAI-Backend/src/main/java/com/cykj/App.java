package com.cykj;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * @BelongsProject: SpringAI-Backend
 * @BelongsPackage: com.cykj
 * @Author: 蔡子航
 * @CreateTime: 2026-07-10 11:46
 * @Description: 智能旅行推荐助手项目后端应用
 * @Version: 1.0
 */
@SpringBootApplication
@MapperScan("com.cykj.mapper")
public class App
{
    public static void main( String[] args )
    {
        SpringApplication.run(App.class, args);
    }
}
