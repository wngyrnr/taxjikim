package com.kh.back.report.service;

import com.kh.back.comment.dto.CommentDto;
import com.kh.back.comment.mapper.CommentMapper;
import com.kh.back.common.exception.ApiException;
import com.kh.back.notification.service.NotificationService;
import com.kh.back.post.dto.PostDto;
import com.kh.back.post.mapper.PostMapper;
import com.kh.back.report.dto.ReportDto;
import com.kh.back.report.mapper.ReportMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportServiceImplTest {

    private final ReportMapper reportMapper = mock(ReportMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final CommentMapper commentMapper = mock(CommentMapper.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final ReportServiceImpl service =
            new ReportServiceImpl(reportMapper, postMapper, commentMapper, notificationService);

    private static final Long REPORTER_ID = 1L;
    private static final Long AUTHOR_ID = 2L;
    private static final Long POST_ID = 10L;

    @Test
    void 본인_게시글은_신고할_수_없다() {
        PostDto post = new PostDto();
        post.setPostId(POST_ID);
        post.setUserId(REPORTER_ID);
        when(postMapper.findById(POST_ID)).thenReturn(post);

        assertThatThrownBy(() -> service.createPostReport(POST_ID, REPORTER_ID, "스팸입니다"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("본인 글은 신고할 수 없습니다");

        verify(reportMapper, never()).insert(any());
    }

    @Test
    void 신고_사유가_공백이면_거부한다() {
        assertThatThrownBy(() -> service.createPostReport(POST_ID, REPORTER_ID, "   "))
                .isInstanceOf(ApiException.class);

        verifyNoInteractions(postMapper, reportMapper);
    }

    @Test
    void 존재하지_않는_게시글_신고는_404다() {
        when(postMapper.findById(POST_ID)).thenReturn(null);

        assertThatThrownBy(() -> service.createPostReport(POST_ID, REPORTER_ID, "스팸입니다"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("게시글을 찾을 수 없습니다");
    }

    @Test
    void 같은_게시글을_중복_신고하면_충돌로_거부한다() {
        PostDto post = new PostDto();
        post.setPostId(POST_ID);
        post.setUserId(AUTHOR_ID);
        when(postMapper.findById(POST_ID)).thenReturn(post);
        when(reportMapper.insert(any())).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> service.createPostReport(POST_ID, REPORTER_ID, "스팸입니다"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("이미 신고한 게시글입니다");
    }

    @Test
    void 본인_댓글은_신고할_수_없다() {
        CommentDto comment = CommentDto.builder().commentId(5L).postId(POST_ID).userId(REPORTER_ID).build();
        when(commentMapper.findById(5L)).thenReturn(comment);

        assertThatThrownBy(() -> service.createCommentReport(POST_ID, 5L, REPORTER_ID, "욕설입니다"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("본인 댓글은 신고할 수 없습니다");
    }

    @Test
    void 다른_게시글_소속_댓글_신고는_404다() {
        CommentDto comment = CommentDto.builder().commentId(5L).postId(999L).userId(AUTHOR_ID).build();
        when(commentMapper.findById(5L)).thenReturn(comment);

        assertThatThrownBy(() -> service.createCommentReport(POST_ID, 5L, REPORTER_ID, "욕설입니다"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("댓글을 찾을 수 없습니다");
    }

    @Test
    void 처리_결과값이_DELETE나_REJECT가_아니면_거부한다() {
        assertThatThrownBy(() -> service.resolveReport(1L, "IGNORE", 99L))
                .isInstanceOf(ApiException.class);

        verifyNoInteractions(reportMapper, postMapper, commentMapper, notificationService);
    }

    @Test
    void 존재하지_않는_신고_처리는_404다() {
        when(reportMapper.findById(1L)).thenReturn(null);

        assertThatThrownBy(() -> service.resolveReport(1L, "REJECT", 99L))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("신고를 찾을 수 없습니다");
    }

    @Test
    void 이미_처리된_신고를_다시_처리하면_충돌이다() {
        ReportDto report = ReportDto.builder().reportId(1L).status("DONE").build();
        when(reportMapper.findById(1L)).thenReturn(report);

        assertThatThrownBy(() -> service.resolveReport(1L, "REJECT", 99L))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("이미 처리된 신고입니다");

        verify(reportMapper, never()).resolve(anyLong(), anyString(), anyLong());
    }

    @Test
    void 게시글_신고를_DELETE로_처리하면_게시글을_삭제하고_같은_대상의_다른_신고도_함께_닫는다() {
        ReportDto report = ReportDto.builder()
                .reportId(1L).status("PENDING").targetType("POST").targetId(POST_ID).reporterId(REPORTER_ID)
                .build();
        when(reportMapper.findById(1L)).thenReturn(report);
        PostDto post = new PostDto();
        post.setTitle("문제의 글");
        when(postMapper.findById(POST_ID)).thenReturn(post);

        service.resolveReport(1L, "DELETE", 99L);

        verify(postMapper).deleteByAdmin(POST_ID);
        verify(commentMapper, never()).deleteByAdmin(any());
        verify(reportMapper).resolve(1L, "DELETE", 99L);
        verify(reportMapper).resolveOthersForTarget("POST", POST_ID, "DELETE", 99L);
        verify(notificationService).notifyReportResolved(REPORTER_ID, POST_ID, "문제의 글", "POST", "DELETE");
    }

    @Test
    void 댓글_신고를_DELETE로_처리하면_댓글만_삭제하고_소속_게시글_제목으로_알린다() {
        Long commentId = 5L;
        ReportDto report = ReportDto.builder()
                .reportId(1L).status("PENDING").targetType("COMMENT").targetId(commentId).reporterId(REPORTER_ID)
                .build();
        when(reportMapper.findById(1L)).thenReturn(report);
        when(commentMapper.findPostIdById(commentId)).thenReturn(POST_ID);
        PostDto post = new PostDto();
        post.setTitle("댓글이 달린 글");
        when(postMapper.findById(POST_ID)).thenReturn(post);

        service.resolveReport(1L, "DELETE", 99L);

        verify(commentMapper).deleteByAdmin(commentId);
        verify(postMapper, never()).deleteByAdmin(any());
        verify(reportMapper).resolveOthersForTarget("COMMENT", commentId, "DELETE", 99L);
        verify(notificationService).notifyReportResolved(REPORTER_ID, POST_ID, "댓글이 달린 글", "COMMENT", "DELETE");
    }

    @Test
    void 소속_게시글이_이미_삭제된_댓글_신고_처리는_기본_제목으로_알린다() {
        Long commentId = 5L;
        ReportDto report = ReportDto.builder()
                .reportId(1L).status("PENDING").targetType("COMMENT").targetId(commentId).reporterId(REPORTER_ID)
                .build();
        when(reportMapper.findById(1L)).thenReturn(report);
        when(commentMapper.findPostIdById(commentId)).thenReturn(null);

        service.resolveReport(1L, "REJECT", 99L);

        verify(notificationService).notifyReportResolved(REPORTER_ID, null, "신고하신 내용", "COMMENT", "REJECT");
    }

    @Test
    void REJECT로_처리하면_삭제나_연쇄_처리_없이_신고_상태만_바뀐다() {
        ReportDto report = ReportDto.builder()
                .reportId(1L).status("PENDING").targetType("POST").targetId(POST_ID).reporterId(REPORTER_ID)
                .build();
        when(reportMapper.findById(1L)).thenReturn(report);
        PostDto post = new PostDto();
        post.setTitle("문제없던 글");
        when(postMapper.findById(POST_ID)).thenReturn(post);

        service.resolveReport(1L, "REJECT", 99L);

        verify(postMapper, never()).deleteByAdmin(any());
        verify(reportMapper, never()).resolveOthersForTarget(any(), any(), any(), any());
        verify(reportMapper).resolve(1L, "REJECT", 99L);
        verify(notificationService).notifyReportResolved(REPORTER_ID, POST_ID, "문제없던 글", "POST", "REJECT");
    }

    @Test
    void 전체_신고_목록_조회는_매퍼_결과를_그대로_돌려준다() {
        ReportDto report = ReportDto.builder().reportId(1L).build();
        when(reportMapper.findAll()).thenReturn(java.util.List.of(report));

        assertThat(service.getReports()).containsExactly(report);
    }
}
