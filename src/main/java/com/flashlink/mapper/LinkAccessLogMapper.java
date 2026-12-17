package com.flashlink.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.flashlink.dto.MetricCountDTO;
import com.flashlink.dto.PvUvSummaryDTO;
import com.flashlink.entity.LinkAccessLogDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

public interface LinkAccessLogMapper extends BaseMapper<LinkAccessLogDO> {

    @Select("SELECT COUNT(*) AS pv, COUNT(DISTINCT ip) AS uv " +
            "FROM t_link_access_log " +
            "WHERE short_code = #{shortCode} AND access_time >= #{startTime}")
    PvUvSummaryDTO selectPvUv(@Param("shortCode") String shortCode,
                              @Param("startTime") LocalDateTime startTime);

    @Select("SELECT os AS name, COUNT(*) AS count " +
            "FROM t_link_access_log " +
            "WHERE short_code = #{shortCode} AND access_time >= #{startTime} " +
            "GROUP BY os ORDER BY count DESC")
    List<MetricCountDTO> selectOsStats(@Param("shortCode") String shortCode,
                                       @Param("startTime") LocalDateTime startTime);

    @Select("SELECT browser AS name, COUNT(*) AS count " +
            "FROM t_link_access_log " +
            "WHERE short_code = #{shortCode} AND access_time >= #{startTime} " +
            "GROUP BY browser ORDER BY count DESC")
    List<MetricCountDTO> selectBrowserStats(@Param("shortCode") String shortCode,
                                            @Param("startTime") LocalDateTime startTime);

    @Select("SELECT ip AS name, COUNT(*) AS count " +
            "FROM t_link_access_log " +
            "WHERE short_code = #{shortCode} AND access_time >= #{startTime} " +
            "GROUP BY ip ORDER BY count DESC LIMIT 5")
    List<MetricCountDTO> selectTopIps(@Param("shortCode") String shortCode,
                                      @Param("startTime") LocalDateTime startTime);
}
