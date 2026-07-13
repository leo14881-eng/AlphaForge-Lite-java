package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.UserApiKey;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户API密钥表 Mapper。
 */
@Mapper
public interface UserApiKeyMapper extends BaseMapper<UserApiKey> {
}
