package com.flashlink;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.flashlink.mapper")
public class FlashLinkApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashLinkApplication.class, args);
    }
}
