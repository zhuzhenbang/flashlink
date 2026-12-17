package com.flashlink.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flashlink.entity.ShortLinkDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface ShortLinkMapper extends BaseMapper<ShortLinkDO> {

    /**
     * 原子累加短链总访问量 PV
     */
    @Update("UPDATE t_link SET total_pv = total_pv + 1 WHERE short_code = #{shortCode} AND del_flag = 0")
    int incrementPv(@Param("shortCode") String shortCode);
}
