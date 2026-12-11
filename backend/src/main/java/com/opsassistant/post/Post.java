package com.opsassistant.post;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.Market;
import com.opsassistant.common.type.SeedRole;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "post")
public class Post {

	@Id
	private String id;

	@Enumerated(EnumType.STRING)
	private Channel channel;

	private String packageId;

	@Enumerated(EnumType.STRING)
	private Market market;

	private String lang;

	private LocalDate postedOn;

	private Integer rating;

	private String appVersion;

	private String body;

	private String sourceRef;

	@Enumerated(EnumType.STRING)
	private SeedRole seedRole;

	private Integer seedOrder;

	private boolean answerable;

	private boolean synthetic;

	private String excerptKo;

	protected Post() {
	}

	public Post(String id, Channel channel, String packageId, Market market, String lang, LocalDate postedOn, Integer rating, String appVersion, String body, String sourceRef, SeedRole seedRole, Integer seedOrder, boolean answerable, boolean synthetic, String excerptKo) {
		this.id = id;
		this.channel = channel;
		this.packageId = packageId;
		this.market = market;
		this.lang = lang;
		this.postedOn = postedOn;
		this.rating = rating;
		this.appVersion = appVersion;
		this.body = body;
		this.sourceRef = sourceRef;
		this.seedRole = seedRole;
		this.seedOrder = seedOrder;
		this.answerable = answerable;
		this.synthetic = synthetic;
		this.excerptKo = excerptKo;
	}

	public String getId() {
		return id;
	}

	public Channel getChannel() {
		return channel;
	}

	public String getPackageId() {
		return packageId;
	}

	public Market getMarket() {
		return market;
	}

	public String getLang() {
		return lang;
	}

	public LocalDate getPostedOn() {
		return postedOn;
	}

	public Integer getRating() {
		return rating;
	}

	public String getAppVersion() {
		return appVersion;
	}

	public String getBody() {
		return body;
	}

	public String getSourceRef() {
		return sourceRef;
	}

	public SeedRole getSeedRole() {
		return seedRole;
	}

	public Integer getSeedOrder() {
		return seedOrder;
	}

	public boolean getAnswerable() {
		return answerable;
	}

	public boolean getSynthetic() {
		return synthetic;
	}

	public String getExcerptKo() {
		return excerptKo;
	}

}
