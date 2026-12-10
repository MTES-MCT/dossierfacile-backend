package fr.gouv.bo.design;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class DesignPreviewConfig implements WebMvcConfigurer {

    private final DesignPreviewInterceptor designPreviewInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(designPreviewInterceptor).addPathPatterns("/bo", "/bo/**", "/error");
    }
}
