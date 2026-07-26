package com.jeevantech.payroll;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PayrollApplication {

    public static void main(String[] args) {
        SpringApplication.run(PayrollApplication.class, args);
    }

    @Bean
    public CommandLineRunner autoMigrateVacanciesColumn(JdbcTemplate jdbcTemplate) {
        return args -> {
            try {
                jdbcTemplate.execute("ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS number_of_vacancies INT;");
                jdbcTemplate.execute("ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS effective_from VARCHAR(50);");
                jdbcTemplate.execute("ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS effective_to VARCHAR(50);");
                System.out.println(">>> Auto-migration successful: job posting columns verified/added.");
            } catch (Exception e) {
                System.err.println(">>> Auto-migration warning: " + e.getMessage());
            }
        };
    }
}


