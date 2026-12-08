package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.ValidatorFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.audit.StudentAuditRepository;
import com.example.demo.entiy.Student;
import com.example.demo.repository.StudentRepository;
import com.example.demo.service.StudentService;

@ExtendWith(MockitoExtension.class)
class StudentApplicationTests {

    @Mock
    private StudentRepository repository;

    @Mock
    private StudentAuditRepository auditRepository;

    @InjectMocks
    private StudentService service;

    private Student student;

    @BeforeEach
    void setUp() {
        student = new Student();
        student.setId(1);
        student.setName("Test Student");
        student.setRollno(101);
        student.setQualification("BSc");
        student.setCourse("Computer Science");
        student.setYear(3);
        student.setHalTickatno(1001);
    }

    @Test
    void getStudentByIdReturnsRequestedStudent() {
        when(repository.findById(1)).thenReturn(Optional.of(student));

        Student result = service.getStudentById(1);

        assertEquals(1, result.getId());
        assertEquals("Test Student", result.getName());
    }

    @Test
    void getStudentByIdThrowsNotFoundWhenStudentDoesNotExist() {
        when(repository.findById(99)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getStudentById(99));

        assertEquals(404, exception.getStatus().value());
    }

    @Test
    void updateStudentPersistsUpdatedStudent() {
        when(repository.findById(1)).thenReturn(Optional.of(student));
        when(repository.save(student)).thenReturn(student);

        Student changes = new Student();
        changes.setName("Updated Student");
        changes.setRollno(202);
        changes.setYear(2);
        changes.setCourse("Information Technology");
        changes.setQualification("MSc");
        changes.setHalTickatno(2002);

        Student result = service.updateStudent(1, changes);

        assertEquals("Updated Student", result.getName());
        assertEquals(202, result.getRollno());
        verify(repository).save(student);
    }

    @Test
    void deleteStudentDeletesExistingStudent() {
        when(repository.findById(1)).thenReturn(Optional.of(student));

        service.deleteStudent(1);

        verify(repository).delete(student);
    }

    @Test
    void studentValidationRejectsBlankNameAndNonPositiveNumbers() {
        Student invalidStudent = new Student();
        invalidStudent.setName(" ");
        invalidStudent.setQualification("BSc");
        invalidStudent.setCourse("Computer Science");
        invalidStudent.setRollno(0);
        invalidStudent.setYear(-1);
        invalidStudent.setHalTickatno(0);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            Set<ConstraintViolation<Student>> violations = validator.validate(invalidStudent);

            assertFalse(violations.isEmpty());
            assertEquals(4, violations.size());
        }
    }

    @Test
    void studentValidationAcceptsValidStudent() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            assertEquals(0, validator.validate(student).size());
        }
    }
}
