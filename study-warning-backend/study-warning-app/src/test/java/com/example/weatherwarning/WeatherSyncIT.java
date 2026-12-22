package com.example.weatherwarning;

import com.example.weatherwarning.model.SyncResult;
import com.example.weatherwarning.service.WeatherSyncService;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真实联网 + 真实写库的集成测试。
 * 默认关闭：需要本地 MySQL(weather_warning 库) 与公网可达时手动去掉 @Disabled 执行。
 */
@Disabled("需要真实网络与 MySQL，按需手动开启")
@SpringBootTest(properties = {
        "weather.task.run-on-startup=false",
        "weather.task.enabled=false"
})
class WeatherSyncIT {

    @Autowired
    private WeatherSyncService weatherSyncService;

    @Test
    void shouldSyncAllLocations() {
        SyncResult result = weatherSyncService.syncAll();

        assertTrue(result.getSuccess() > 0, "至少一个地点成功");
        assertEquals(0, result.getFailed(), "无失败地点");
        assertTrue(result.getCurrentRows() > 0, "实况有写入");
        assertTrue(result.getDailyRows() > 0, "预报有写入");
    }
}
