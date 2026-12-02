package com.example.demo.model.service;

import com.example.demo.model.domain.Enrollment;
import com.example.demo.model.domain.Member;
import com.example.demo.model.domain.Post;
import com.example.demo.model.dto.Notification;
import com.example.demo.model.dto.SeatMessage;
import com.example.demo.model.repository.EnrollmentRepository;
import com.example.demo.model.repository.MemberRepository;
import com.example.demo.model.repository.PostRepository;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EnrollmentService {

    private final EnrollmentRepository enrollmentRepository;
    private final PostRepository postRepository;
    private final MemberRepository memberRepository;
    private final ApplicationEventPublisher eventPublisher;

    public EnrollmentService(
            EnrollmentRepository enrollmentRepository,
            PostRepository postRepository,
            MemberRepository memberRepository,
            ApplicationEventPublisher eventPublisher) {
        this.enrollmentRepository = enrollmentRepository;
        this.postRepository = postRepository;
        this.memberRepository = memberRepository;
        this.eventPublisher = eventPublisher;
    }

    public List<Enrollment> findMine(String username) {
        return enrollmentRepository.findByMember_UsernameOrderByIdDesc(username);
    }

    @Transactional
    public int confirm(String username, Collection<Long> postIds) {
        if (postIds.isEmpty()) {
            throw new IllegalStateException("바구니가 비어 있습니다.");
        }
        Member member = memberRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("회원이 존재하지 않습니다."));

        Set<Long> orderedPostIds = new TreeSet<>(postIds);
        for (Long postId : orderedPostIds) {
            Post post = postRepository.findByIdForUpdate(postId)
                    .orElseThrow(() -> new IllegalStateException("삭제된 모집글이 바구니에 있습니다."));
            if (!post.isRecruit()) {
                throw new IllegalStateException("모집글이 아닌 글이 바구니에 있습니다.");
            }
            if (enrollmentRepository.existsByMemberAndPost(member, post)) {
                throw new IllegalStateException("이미 신청한 모집글입니다 : " + post.getTitle());
            }
            if (post.isFull()) {
                throw new IllegalStateException("정원이 마감되었습니다 : " + post.getTitle());
            }

            Enrollment enrollment = new Enrollment();
            enrollment.setMember(member);
            enrollment.setPost(post);
            enrollment.setCreatedAt(LocalDateTime.now());
            try {
                enrollmentRepository.save(enrollment);
            } catch (DataIntegrityViolationException e) {
                throw new IllegalStateException("이미 신청한 모집글입니다 : " + post.getTitle(), e);
            }
            post.setAppliedCount(post.getAppliedCount() + 1);
            eventPublisher.publishEvent(SeatMessage.from(post));
            String writer = post.getAuthor().getUsername();
            if (!writer.equals(username)) {
                eventPublisher.publishEvent(new Notification(
                        writer,
                        member.getName() + "님이 '" + post.getTitle() + "'에 신청했습니다. ("
                                + post.getAppliedCount() + "/" + post.getCapacity() + ")",
                        post.getId()));
            }
        }
        return orderedPostIds.size();
    }

    @Transactional
    public void cancel(Long id, String username) {
        Enrollment enrollment = enrollmentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "신청 내역이 존재하지 않습니다."));
        if (!enrollment.getMember().getUsername().equals(username)) {
            throw new AccessDeniedException("본인의 신청만 취소할 수 있습니다.");
        }
        Post post = enrollment.getPost();
        post.setAppliedCount(Math.max(0, post.getAppliedCount() - 1));
        enrollmentRepository.delete(enrollment);
        eventPublisher.publishEvent(SeatMessage.from(post));
        String writer = post.getAuthor().getUsername();
        if (!writer.equals(username)) {
            eventPublisher.publishEvent(new Notification(
                    writer,
                    enrollment.getMember().getName() + "님이 '" + post.getTitle()
                            + "' 신청을 취소했습니다.",
                    post.getId()));
        }
    }
}
