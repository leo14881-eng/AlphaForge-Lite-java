package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.UserVirtualAccount;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/**
 * 用户虚拟账户表 Mapper。
 */
@Mapper
public interface UserVirtualAccountMapper extends BaseMapper<UserVirtualAccount> {

    /**
     * 原子扣减余额：只有余额充足时才扣减成功（返回受影响行数 1），否则返回 0。
     * 交易引擎的并发锁粒度是"用户+资产"，同一用户不同资产的买卖会并发修改同一行余额，
     * 不能用"先查后改再 updateById"的读-改-写方式，否则会丢失更新、超额扣款。
     */
    @Update("UPDATE user_virtual_account SET usdt_balance = usdt_balance - #{amount} "
            + "WHERE user_id = #{userId} AND usdt_balance >= #{amount}")
    int deductBalanceAtomically(@Param("userId") Long userId, @Param("amount") BigDecimal amount);

    /**
     * 原子增加余额（返回受影响行数）。
     */
    @Update("UPDATE user_virtual_account SET usdt_balance = usdt_balance + #{amount} WHERE user_id = #{userId}")
    int increaseBalanceAtomically(@Param("userId") Long userId, @Param("amount") BigDecimal amount);
}
