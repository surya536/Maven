package com.example.demo.controler;

import java.util.List;

import javax.validation.Valid;

import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.entiy.Student;
import com.example.demo.service.StudentService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@RequestMapping("/api/students")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:5173"})
@Tag(name = "Students", description = "Create, retrieve, update and delete student records")
@SecurityRequirement(name = "bearerAuth")
public class StudentControler {

    private final StudentService service;

    public StudentControler(StudentService service) {
        this.service = service;
    }

    @Operation(summary = "Create a student", description = "Creates one student after validating all required fields.")
    @PostMapping
    public Student addStudent(@Valid @RequestBody Student student) {
        return service.saveStudent(student);
    }

    @Operation(summary = "Create students in bulk", description = "Creates multiple students. Every student is validated.")
    @PostMapping("/bulk")
    public List<Student> addStudents(@Valid @RequestBody List<@Valid Student> students) {
        return service.saveStudents(students);
    }

    @Operation(summary = "List students", description = "Returns all student records.")
    @GetMapping
    public List<Student> findAllStudents() {
        return service.getAllStudents();
    }

    @Operation(summary = "Get a student", description = "Returns the student matching the supplied ID, or 404 if it does not exist.")
    @GetMapping("/{id}")
    public Student findStudentById(@PathVariable Integer id) {
        return service.getStudentById(id);
    }

    @Operation(summary = "Update a student", description = "Replaces the editable fields of an existing student record.")
    @PutMapping("/{id}")
    public Student updateStudent(@PathVariable Integer id,
                                 @Valid @RequestBody Student student) {
        return service.updateStudent(id, student);
    }

    @Operation(summary = "Delete a student", description = "Deletes the student matching the supplied ID.")
    @DeleteMapping("/{id}")
    public void deleteStudent(@PathVariable Integer id) {
        service.deleteStudent(id);
    }
}
