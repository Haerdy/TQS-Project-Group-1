FROM python:3.12-slim

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY simulator.py .
COPY scenario.yml /config/scenario.yml

ENV SIMULATOR_MQTT_HOST=broker
ENV SIMULATOR_MQTT_PORT=1883
ENV SIMULATOR_SCENARIO_FILE=/config/scenario.yml

CMD ["python", "simulator.py"]