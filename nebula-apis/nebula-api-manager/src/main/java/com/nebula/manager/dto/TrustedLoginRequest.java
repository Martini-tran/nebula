package com.nebula.manager.dto;

import lombok.Data;

/**
 * 受信任设备自动续登与登出吊销请求
 * 1. 携带客户端持久化的设备标识与 30 天信任凭证，实现免密无感续签登录会话
 * 2. 主动登出时同样可传入该对象以即时吊销当前设备的信任凭证
 *
 * @date: 2026-12-27 20:03:00
 * @author xiangqian
 */
@Data
public class TrustedLoginRequest {

    /**
     * 客户端设备唯一标识（与签发时绑定）
     */
    private String deviceId;

    /**
     * 30 天设备信任凭证（明文仅由客户端本地持有，服务端仅存 SHA-256 摘要）
     */
    private String trustedDeviceToken;
}
