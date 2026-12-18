package dpp.repository.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class Jackson2MvcConfiguration implements WebMvcConfigurer {
    private final ObjectMapper objectMapper;

    Jackson2MvcConfiguration(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // This service deliberately serves Jackson 2 through spring-boot-jackson2, so the
    // Jackson 2 converter and this hook are both expected to be deprecated for removal.
    // Revisit together with the Jackson 3 migration, not by silencing one call site.
    @SuppressWarnings("removal")
    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        int stringConverterIndex = -1;
        for (int index = 0; index < converters.size(); index++) {
            if (converters.get(index) instanceof StringHttpMessageConverter) {
                stringConverterIndex = index;
                break;
            }
        }
        converters.removeIf(MappingJackson2HttpMessageConverter.class::isInstance);
        converters.add(stringConverterIndex + 1, new MappingJackson2HttpMessageConverter(objectMapper));
    }
}
