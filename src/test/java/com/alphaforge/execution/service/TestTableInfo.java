package com.alphaforge.execution.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

/**
 * 纯单元测试（不启动 Spring/数据库）时，MyBatis-Plus 的 Lambda 条件构造器需要实体的 TableInfo 缓存，
 * 这里手动初始化一次。
 */
final class TestTableInfo {

    private TestTableInfo() {
    }

    static void init(Class<?>... entityClasses) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> clazz : entityClasses) {
            if (TableInfoHelper.getTableInfo(clazz) == null) {
                TableInfoHelper.initTableInfo(assistant, clazz);
            }
        }
    }
}
