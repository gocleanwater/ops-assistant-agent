package com.opsassistant.config;

import com.opsassistant.visitor.VisitorIdArgumentResolver;
import com.opsassistant.visitor.VisitorService;
import java.util.List;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

	private final OpsProperties ops;
	private final VisitorService visitors;

	public WebConfig(OpsProperties ops, @Lazy VisitorService visitors) {
		this.ops = ops;
		this.visitors = visitors;
	}

	@Override
	public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
		resolvers.add(new VisitorIdArgumentResolver(visitors));
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/**")
				.allowedOrigins(ops.corsAllowedOrigins().toArray(String[]::new))
				.allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
				.allowedHeaders("X-Visitor-Id", "Content-Type");
	}
}
