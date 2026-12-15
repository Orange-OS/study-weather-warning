package com.example.weatherwarning.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.entity.WeatherGridFile;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 网格文件台账 Mapper。
 */
public interface WeatherGridFileMapper extends BaseMapper<WeatherGridFile> {

    /**
     * 按唯一键 (source_id, init_time) 幂等写入：同一个起报无论重跑多少次都只有一行。
     */
    @Insert("<script>"
            + "INSERT INTO weather_grid_file "
            + "(source_id, source_code, source_name, model, resolution, stream, data_type, init_time, "
            + " first_step, last_step, step_count, step_spec, param_codes, field_count, file_name, file_path, "
            + " file_size, checksum, status, error_msg, start_time, finish_time, cost_ms) VALUES "
            + "(#{f.sourceId}, #{f.sourceCode}, #{f.sourceName}, #{f.model}, #{f.resolution}, #{f.stream}, "
            + " #{f.dataType}, #{f.initTime}, #{f.firstStep}, #{f.lastStep}, #{f.stepCount}, #{f.stepSpec}, "
            + " #{f.paramCodes}, #{f.fieldCount}, #{f.fileName}, #{f.filePath}, #{f.fileSize}, #{f.checksum}, "
            + " #{f.status}, #{f.errorMsg}, #{f.startTime}, #{f.finishTime}, #{f.costMs}) "
            + "ON DUPLICATE KEY UPDATE "
            + " source_code = VALUES(source_code), source_name = VALUES(source_name), model = VALUES(model), "
            + " resolution = VALUES(resolution), stream = VALUES(stream), data_type = VALUES(data_type), "
            + " first_step = VALUES(first_step), last_step = VALUES(last_step), step_count = VALUES(step_count), "
            + " step_spec = VALUES(step_spec), param_codes = VALUES(param_codes), field_count = VALUES(field_count), "
            + " file_name = VALUES(file_name), file_path = VALUES(file_path), file_size = VALUES(file_size), "
            + " checksum = VALUES(checksum), status = VALUES(status), error_msg = VALUES(error_msg), "
            + " start_time = VALUES(start_time), finish_time = VALUES(finish_time), cost_ms = VALUES(cost_ms)"
            + "</script>")
    int upsert(@Param("f") WeatherGridFile file);

    /**
     * 取某源某起报的台账行。
     */
    @Select("SELECT * FROM weather_grid_file WHERE source_id = #{sourceId} AND init_time = #{initTime} LIMIT 1")
    WeatherGridFile selectBySourceAndInit(@Param("sourceId") Long sourceId, @Param("initTime") LocalDateTime initTime);

    /**
     * 取某源已就绪且早于指定时间的台账行，用于按保留期清理。
     */
    @Select("SELECT * FROM weather_grid_file WHERE source_id = #{sourceId} AND status = 'READY' "
            + "AND init_time < #{before} ORDER BY init_time")
    List<WeatherGridFile> selectExpired(@Param("sourceId") Long sourceId, @Param("before") LocalDateTime before);
}
