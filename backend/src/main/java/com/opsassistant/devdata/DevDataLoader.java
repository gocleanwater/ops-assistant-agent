package com.opsassistant.devdata;

import com.opsassistant.app.AppRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** dev 프로필에서 서버가 뜰 때 app 표가 비어 있으면 개발용 고정 데이터를 넣는다. */
@Component
@Profile("dev")
public class DevDataLoader implements ApplicationRunner {

	private final AppRepository apps;
	private final DevFixture fixture;

	public DevDataLoader(AppRepository apps, DevFixture fixture) {
		this.apps = apps;
		this.fixture = fixture;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (apps.count() == 0) {
			fixture.load();
		}
	}
}
