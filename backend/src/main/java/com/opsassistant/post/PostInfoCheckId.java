package com.opsassistant.post;

import com.opsassistant.common.type.InfoKey;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.io.Serializable;

@Embeddable
public record PostInfoCheckId(String postId, @Enumerated(EnumType.STRING) InfoKey infoKey) implements Serializable {
}
