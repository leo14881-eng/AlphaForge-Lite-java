package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.User;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户表 Mapper，继承 MyBatis-Plus BaseMapper 获得开箱即用的单表 CRUD 能力。
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}
