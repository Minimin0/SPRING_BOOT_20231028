package com.example.demo.model.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.model.domain.Enrollment;
import com.example.demo.model.domain.Member;
import com.example.demo.model.domain.Post;
import com.example.demo.model.repository.EnrollmentRepository;
import com.example.demo.model.repository.MemberRepository;
import com.example.demo.model.repository.PostRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class EnrollmentServiceTests {

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private PostRepository postRepository;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private EnrollmentService enrollmentService;

    @BeforeEach
    void setUp() {
        enrollmentService = new EnrollmentService(
                enrollmentRepository, postRepository, memberRepository, eventPublisher);
    }

    @Test
    void confirmsEveryRecruitPostInCart() {
        Member member = member("student1");
        Post first = recruit(1L, "자바 스터디", 3, 0);
        Post second = recruit(2L, "스프링 특강", 2, 1);
        when(memberRepository.findByUsername("student1")).thenReturn(Optional.of(member));
        when(postRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(first));
        when(postRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(second));

        int count = enrollmentService.confirm("student1", List.of(2L, 1L));

        assertEquals(2, count);
        assertEquals(1, first.getAppliedCount());
        assertEquals(2, second.getAppliedCount());
        verify(enrollmentRepository, org.mockito.Mockito.times(2)).save(any(Enrollment.class));
        verify(eventPublisher, org.mockito.Mockito.times(4)).publishEvent(any(Object.class));
        InOrder lockOrder = inOrder(postRepository);
        lockOrder.verify(postRepository).findByIdForUpdate(1L);
        lockOrder.verify(postRepository).findByIdForUpdate(2L);
    }

    @Test
    void rejectsFullRecruitPostWithoutSaving() {
        Member member = member("student1");
        Post full = recruit(1L, "마감 특강", 1, 1);
        when(memberRepository.findByUsername("student1")).thenReturn(Optional.of(member));
        when(postRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(full));

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> enrollmentService.confirm("student1", List.of(1L)));

        assertEquals("정원이 마감되었습니다 : 마감 특강", error.getMessage());
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void translatesUniqueConstraintFailureToDuplicateEnrollmentMessage() {
        Member member = member("student1");
        Post post = recruit(1L, "자바 스터디", 3, 0);
        when(memberRepository.findByUsername("student1")).thenReturn(Optional.of(member));
        when(postRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(post));
        when(enrollmentRepository.save(any(Enrollment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> enrollmentService.confirm("student1", List.of(1L)));

        assertEquals("이미 신청한 모집글입니다 : 자바 스터디", error.getMessage());
        assertEquals(0, post.getAppliedCount());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void cancelsOwnEnrollmentAndRestoresSeat() {
        Member member = member("student1");
        Post post = recruit(1L, "자바 스터디", 3, 1);
        Enrollment enrollment = new Enrollment();
        enrollment.setMember(member);
        enrollment.setPost(post);
        when(enrollmentRepository.findById(7L)).thenReturn(Optional.of(enrollment));

        enrollmentService.cancel(7L, "student1");

        assertEquals(0, post.getAppliedCount());
        verify(enrollmentRepository).delete(enrollment);
        verify(eventPublisher, org.mockito.Mockito.times(2)).publishEvent(any(Object.class));
    }

    @Test
    void rejectsCancellingAnotherUsersEnrollment() {
        Enrollment enrollment = new Enrollment();
        enrollment.setMember(member("student1"));
        enrollment.setPost(recruit(1L, "자바 스터디", 3, 1));
        when(enrollmentRepository.findById(7L)).thenReturn(Optional.of(enrollment));

        assertThrows(
                AccessDeniedException.class,
                () -> enrollmentService.cancel(7L, "student2"));

        verify(enrollmentRepository, never()).delete(any());
    }

    private Post recruit(Long id, String title, int capacity, int appliedCount) {
        Post post = new Post();
        post.setId(id);
        post.setTitle(title);
        post.setCapacity(capacity);
        post.setAppliedCount(appliedCount);
        post.setAuthor(member("admin"));
        return post;
    }

    private Member member(String username) {
        Member member = new Member();
        member.setUsername(username);
        member.setName(username);
        return member;
    }
}
