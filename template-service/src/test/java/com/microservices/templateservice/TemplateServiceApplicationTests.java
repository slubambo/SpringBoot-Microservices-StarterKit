package com.microservices.templateservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestDatabase.class)
class TemplateServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
