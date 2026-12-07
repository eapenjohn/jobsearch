package com.jobsearch.controller

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration(proxyBeanMethods = false)
class WebConfig(
    // Browser origins allowed to call the /api endpoints directly (CORS). Set in application-dev.yml; empty = none.
    @Value("\${jobsearch.cors.allowed-origins:}") private val allowedOrigins: List<String>,
) : WebMvcConfigurer {

    override fun addCorsMappings(registry: CorsRegistry) {
        val origins = allowedOrigins.map { it.trim() }.filter { it.isNotEmpty() }
        if (origins.isEmpty()) return
        registry.addMapping("/api/**")
            .allowedOrigins(*origins.toTypedArray())
            .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            .allowedHeaders("*")
            .maxAge(3600)
    }

    @Bean
    fun openApi(): OpenAPI = OpenAPI().info(
        Info()
            .title("Job Tracker API")
            .version("v1")
            .description("Job openings discovered from configured sources, applied-job tracking and source management."),
    )
}
