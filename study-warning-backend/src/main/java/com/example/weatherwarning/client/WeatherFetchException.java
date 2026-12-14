package com.example.weatherwarning.client;

/**
 * 天气数据抓取失败。
 */
public class WeatherFetchException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public WeatherFetchException(String message) {
        super(message);
    }

    public WeatherFetchException(String message, Throwable cause) {
        super(message, cause);
    }
}
