package com.spm.course.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 1.3.2 课程留言板 DTO。留言作者始终取自登录主体，请求体不接受 authorId。
 */
public final class MessageDtos {

    private MessageDtos() {
    }

    /**
     * 发表主留言（parentId 为空）或回复（parentId 为同课程主留言 ID）。
     * 请求体即使携带 authorId 也会被忽略。
     */
    public record MessageCreateRequest(
            Long courseId,
            Long parentId,
            String content) {
    }

    /**
     * 留言数据。主留言的 replies 为按创建时间升序排列的一层回复；
     * 回复只保留一层，回复的 replies 恒为空列表。
     */
    public record MessageData(
            Long id,
            Long courseId,
            Long authorId,
            String authorDisplayName,
            String content,
            Long parentId,
            OffsetDateTime createdAt,
            List<MessageData> replies) {

        public MessageData {
            replies = replies == null ? List.of() : List.copyOf(replies);
        }
    }

    public record MessageDeleteData(
            Long messageId,
            boolean deleted) {
    }
}
