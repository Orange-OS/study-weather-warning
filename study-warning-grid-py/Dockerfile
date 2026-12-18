ARG PYTHON_IMAGE=python:3.11-slim
FROM ${PYTHON_IMAGE}

ARG PIP_INDEX_URL=https://pypi.org/simple

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    WEATHER_GRID_HOST=0.0.0.0 \
    WEATHER_GRID_PORT=8000

WORKDIR /app

COPY pyproject.toml README.md ./
COPY src ./src

RUN pip install --no-cache-dir --no-compile --index-url "$PIP_INDEX_URL" . \
    && useradd --create-home --uid 10001 weathergrid

USER weathergrid
EXPOSE 8000

CMD ["sh", "-c", "exec uvicorn weather_grid.api:app --host \"$WEATHER_GRID_HOST\" --port \"$WEATHER_GRID_PORT\""]
