package com.example.demo.service;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.audit.StudentAuditEvent;
import com.example.demo.audit.StudentAuditRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entiy.Student;
import com.example.demo.repository.StudentRepository;

@Service
public class StudentService {

    private final StudentRepository repository;
    private final StudentAuditRepository auditRepository;

    public StudentService(StudentRepository repository, StudentAuditRepository auditRepository) {
        this.repository = repository;
        this.auditRepository = auditRepository;
    }

    // Save one student
    @Transactional
    public Student saveStudent(Student student) {
        Student saved = repository.save(student);
        recordAudit("CREATE", saved.getId());
        return saved;
    }

    // Save multiple students
    @Transactional
    public List<Student> saveStudents(List<Student> students) {
        List<Student> saved = repository.saveAll(students);
        saved.forEach(student -> recordAudit("CREATE", student.getId()));
        return saved;
    }

    // Get all students
    public List<Student> getAllStudents() {
        return repository.findAll();
    }

    // Get one student by ID
    public Student getStudentById(Integer id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Student not found with id: " + id));
    }

    // Update an existing student
    @Transactional
    public Student updateStudent(Integer id, Student student) {
        Student existingStudent = getStudentById(id);

        existingStudent.setName(student.getName());
        existingStudent.setRollno(student.getRollno());
        existingStudent.setYear(student.getYear());
        existingStudent.setCourse(student.getCourse());
        existingStudent.setQualification(student.getQualification());
        existingStudent.setHalTickatno(student.getHalTickatno());

        Student updated = repository.save(existingStudent);
        recordAudit("UPDATE", updated.getId());
        return updated;
    }

    // Delete a student
    @Transactional
    public void deleteStudent(Integer id) {
        Student existingStudent = getStudentById(id);
        recordAudit("DELETE", existingStudent.getId());
        repository.delete(existingStudent);
    }

    private void recordAudit(String action, Integer studentId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String actor = authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())
                ? "system"
                : authentication.getName();

        auditRepository.save(new StudentAuditEvent(
                actor, action, "STUDENT", String.valueOf(studentId)));
    }
}
