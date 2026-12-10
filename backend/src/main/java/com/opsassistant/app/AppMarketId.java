package com.opsassistant.app;

import com.opsassistant.common.type.Market;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.io.Serializable;

@Embeddable
public record AppMarketId(String packageId, @Enumerated(EnumType.STRING) Market market) implements Serializable {
}
