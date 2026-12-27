package com.microservices.observability;

import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;

/** Spring Boot sends traces and metrics by itself. This sends the log lines too. */
@AutoConfiguration
@Profile("observability")
public class LogExportAutoConfiguration {

	@Bean
	SmartInitializingSingleton logExport(OpenTelemetry openTelemetry) {
		return () -> {
			LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
			OpenTelemetryAppender appender = new OpenTelemetryAppender();
			appender.setContext(logback);
			appender.setOpenTelemetry(openTelemetry);
			appender.start();
			logback.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(appender);
		};
	}

}
