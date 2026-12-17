package com.flashlink.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class CreateLinkRespDTO {

    private String shortCode;
    private String fullShortUrl;
    private String originUrl;
    private String gid;
}
