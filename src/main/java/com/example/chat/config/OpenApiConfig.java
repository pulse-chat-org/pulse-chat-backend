package com.example.chat.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.chat.constants.OpenApiConstants;
import com.example.chat.security.FirebaseAuthFilter;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .components(new Components()
                        .addSecuritySchemes(OpenApiConstants.SECURITY_SCHEME_NAME,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme(OpenApiConstants.SECURITY_SCHEME)
                                        .bearerFormat(OpenApiConstants.BEARER_FORMAT)
                        ))
                .addSecurityItem(new SecurityRequirement().addList(OpenApiConstants.SECURITY_SCHEME_NAME))
                .info(new Info()
                        .title(OpenApiConstants.TITLE)
                        .version(OpenApiConstants.VERSION));
    }

        @Bean
        public FilterRegistrationBean<FirebaseAuthFilter> firebaseAuthFilterRegistration(FirebaseAuthFilter filter) {
                FilterRegistrationBean<FirebaseAuthFilter> reg = new FilterRegistrationBean<>();
                reg.setFilter(filter);
                reg.addUrlPatterns("/api/*");
                reg.setOrder(OpenApiConstants.FILTER_ORDER);
                return reg;
        }
}
