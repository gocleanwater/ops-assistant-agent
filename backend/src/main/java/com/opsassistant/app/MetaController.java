package com.opsassistant.app;

import com.opsassistant.common.type.RejectReason;
import com.opsassistant.config.OpsProperties;
import com.opsassistant.visitor.VisitorId;
import com.opsassistant.replay.LivePlaySettings;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API 1.1 GET /meta. */
@RestController
@RequestMapping("/api/v1")
public class MetaController {

	public record AppDto(String packageId, String nameKo, String nameJa, boolean processed) {
	}

	public record RejectReasonDto(String code, String label) {
	}

	public record MetaResponse(LocalDate demoDate, String banner, int windowDays, List<AppDto> apps,
			List<RejectReasonDto> rejectReasons) {
	}

	private final OpsProperties props;
	private final AppRepository apps;
	private final LivePlaySettings livePlay;

	public MetaController(OpsProperties props, AppRepository apps, LivePlaySettings livePlay) {
		this.props = props;
		this.apps = apps;
		this.livePlay = livePlay;
	}

	@GetMapping("/meta")
	public MetaResponse meta(VisitorId visitorId, HttpServletResponse response) {
		response.setHeader("X-Live-Play-Diagnostics", "1");
		response.setHeader("X-Live-Play-Enabled", Boolean.toString(livePlay.enabled()));
		List<AppDto> appDtos = apps.findAll().stream()
				.sorted(Comparator.comparing(App::getPackageId))
				.map(a -> new AppDto(a.getPackageId(), a.getNameKo(), a.getNameJa(), a.getProcessed()))
				.toList();
		List<RejectReasonDto> reasons = Arrays.stream(RejectReason.values())
				.map(r -> new RejectReasonDto(r.name(), r.label()))
				.toList();
		return new MetaResponse(props.demoDate(), props.banner(), props.windowDays(), appDtos, reasons);
	}
}
