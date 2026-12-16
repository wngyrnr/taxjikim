package com.kh.back.comment.service;

import com.kh.back.comment.mapper.CommentMapper;
import com.kh.back.common.exception.ApiException;
import com.kh.back.common.validation.PostValidator;
import com.kh.back.notification.service.NotificationService;
import com.kh.back.post.dto.PostDto;
import com.kh.back.post.mapper.PostMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 비공개 QNA 글의 댓글은 글 상세(PostServiceImpl.findById)와 같은 기준으로만 보여야 한다.
 * 이 기준이 빠져 있던 게 실제 버그였다(누구나 비공개 QNA의 댓글만은 그대로 볼 수 있었음).
 */
class CommentServiceImplTest {

    private final CommentMapper commentMapper = mock(CommentMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final PostValidator postValidator = mock(PostValidator.class);
    private final CommentServiceImpl service =
            new CommentServiceImpl(commentMapper, postMapper, notificationService, postValidator);

    private static final Long POST_ID = 10L;
    private static final Long OWNER_ID = 1L;
    private static final Long STRANGER_ID = 2L;

    private PostDto privateQna() {
        PostDto post = new PostDto();
        post.setPostId(POST_ID);
        post.setUserId(OWNER_ID);
        post.setPostType("QNA");
        post.setPublic(false);
        return post;
    }

    @Test
    void 비공개_QNA_댓글은_작성자_본인에게는_보인다() {
        when(postMapper.findById(POST_ID)).thenReturn(privateQna());
        when(postValidator.currentUserIdOrNull()).thenReturn(OWNER_ID);

        service.findByPostId(POST_ID);

        verify(commentMapper).findByPostId(POST_ID);
    }

    @Test
    void 비공개_QNA_댓글은_관리자에게도_보인다() {
        when(postMapper.findById(POST_ID)).thenReturn(privateQna());
        when(postValidator.currentUserIdOrNull()).thenReturn(STRANGER_ID);
        when(postValidator.hasAdminRole()).thenReturn(true);

        service.findByPostId(POST_ID);

        verify(commentMapper).findByPostId(POST_ID);
    }

    @Test
    void 비공개_QNA_댓글은_제3자에게는_글이_없는_것처럼_404다() {
        when(postMapper.findById(POST_ID)).thenReturn(privateQna());
        when(postValidator.currentUserIdOrNull()).thenReturn(STRANGER_ID);
        when(postValidator.hasAdminRole()).thenReturn(false);

        assertThatThrownBy(() -> service.findByPostId(POST_ID))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("게시글을 찾을 수 없습니다");

        verify(commentMapper, never()).findByPostId(any());
    }

    @Test
    void 비공개_QNA_댓글은_비로그인_방문자에게도_404다() {
        when(postMapper.findById(POST_ID)).thenReturn(privateQna());
        when(postValidator.currentUserIdOrNull()).thenReturn(null);

        assertThatThrownBy(() -> service.findByPostId(POST_ID))
                .isInstanceOf(ApiException.class);

        verify(commentMapper, never()).findByPostId(any());
    }

    @Test
    void 공개_QNA_댓글은_누구나_볼_수_있다() {
        PostDto post = privateQna();
        post.setPublic(true);
        when(postMapper.findById(POST_ID)).thenReturn(post);
        when(postValidator.currentUserIdOrNull()).thenReturn(null);

        service.findByPostId(POST_ID);

        verify(commentMapper).findByPostId(POST_ID);
    }

    @Test
    void QNA가_아닌_게시판_댓글은_비공개_여부와_무관하게_항상_보인다() {
        PostDto post = new PostDto();
        post.setPostId(POST_ID);
        post.setUserId(OWNER_ID);
        post.setPostType("INFO");
        when(postMapper.findById(POST_ID)).thenReturn(post);
        when(postValidator.currentUserIdOrNull()).thenReturn(null);

        service.findByPostId(POST_ID);

        verify(commentMapper).findByPostId(POST_ID);
    }

    @Test
    void 존재하지_않는_게시글의_댓글_조회는_404다() {
        when(postMapper.findById(POST_ID)).thenReturn(null);

        assertThatThrownBy(() -> service.findByPostId(POST_ID))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("게시글을 찾을 수 없습니다");
    }
}
