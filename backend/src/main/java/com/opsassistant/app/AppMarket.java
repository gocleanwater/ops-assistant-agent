package com.opsassistant.app;

import com.opsassistant.common.type.Market;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "app_market")
public class AppMarket {

	@EmbeddedId
	private AppMarketId id;

	private int collectedCount;

	private boolean capReached;

	private LocalDate firstReviewOn;

	private LocalDate rangeStart;

	private LocalDate rangeEnd;

	protected AppMarket() {
	}

	public AppMarket(String packageId, Market market, int collectedCount, boolean capReached, LocalDate firstReviewOn, LocalDate rangeStart, LocalDate rangeEnd) {
		this.id = new AppMarketId(packageId, market);
		this.collectedCount = collectedCount;
		this.capReached = capReached;
		this.firstReviewOn = firstReviewOn;
		this.rangeStart = rangeStart;
		this.rangeEnd = rangeEnd;
	}

	public String getPackageId() {
		return id.packageId();
	}

	public Market getMarket() {
		return id.market();
	}

	public int getCollectedCount() {
		return collectedCount;
	}

	public boolean getCapReached() {
		return capReached;
	}

	public LocalDate getFirstReviewOn() {
		return firstReviewOn;
	}

	public LocalDate getRangeStart() {
		return rangeStart;
	}

	public LocalDate getRangeEnd() {
		return rangeEnd;
	}

	public AppMarketId getId() {
		return id;
	}

}
