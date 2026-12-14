# 固定运行镜像：只装 JRE，不含业务 jar。
# jar 由 docker-compose 以只读卷挂载到 /app/app.jar，日志目录挂载到 /app/logs。
# 因此更新版本只需替换宿主机上的 jar 后重启容器，不需要重建镜像、不需要重新部署。
FROM eclipse-temurin:8-jre

# 用 Debian 版 temurin 而非 alpine：alpine 版 JRE 缺 EC 加密支持，
# 访问 Open-Meteo 的 HTTPS 会因 ECDHE 套件为 0 握手失败

WORKDIR /app

# 挂载点：jar 与日志
VOLUME ["/app/logs"]

# jar 与日志均由外部挂载；缺少 jar 时给出明确提示而不是晦涩的 ClassNotFound
ENTRYPOINT ["sh", "-c", "test -f /app/app.jar || { echo '[ERROR] /app/app.jar 未挂载，请检查 docker-compose volumes'; exit 1; }; exec java -jar /app/app.jar"]
