package com.example.demo.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.model.service.EnrollmentService;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class EnrollmentApiControllerTests {

    @Mock
    private EnrollmentService enrollmentService;

    @Test
    void enrollsAuthenticatedUserThroughTheApi() {
        EnrollmentApiController controller = new EnrollmentApiController(enrollmentService);
        Principal principal = () -> "user01";
        when(enrollmentService.confirm("user01", List.of(3L, 4L))).thenReturn(2);

        Map<String, Object> response = controller.enroll(List.of(3L, 4L), principal);

        assertEquals("user01", response.get("username"));
        assertEquals("2개 모집글 신청이 확정되었습니다.", response.get("message"));
        verify(enrollmentService).confirm("user01", List.of(3L, 4L));
    }

    @Test
    void mapsEnrollmentConflictsToHttp409() {
        ApiExceptionHandler handler = new ApiExceptionHandler();

        ResponseEntity<Map<String, String>> response = handler.conflict(
                new IllegalStateException("정원이 마감되었습니다 : 특강"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("정원이 마감되었습니다 : 특강", response.getBody().get("error"));
    }
}
