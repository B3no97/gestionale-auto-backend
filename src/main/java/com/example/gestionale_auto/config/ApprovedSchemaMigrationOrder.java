package com.example.gestionale_auto.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;

/** Ensures additive migrations complete before Hibernate builds its entity metadata. */
@Configuration
public class ApprovedSchemaMigrationOrder {
    @Bean
    static BeanFactoryPostProcessor approvedSchemaBeforeHibernate() {
        return beanFactory -> {
            var definition = beanFactory.getBeanDefinition("entityManagerFactory");
            String[] current = definition.getDependsOn();
            String[] dependencies = current == null ? new String[1] : java.util.Arrays.copyOf(current, current.length + 1);
            dependencies[dependencies.length - 1] = "approvedSchemaMigration";
            definition.setDependsOn(dependencies);
        };
    }
}
