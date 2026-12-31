package com.spm.resource.service;

/**
 * 资源被删除后发布的领域事件，供预览缓存清理等非核心链路订阅。
 *
 * @param resourceId 被删除的资源 ID
 */
public record ResourceDeletedEvent(long resourceId) {
}
