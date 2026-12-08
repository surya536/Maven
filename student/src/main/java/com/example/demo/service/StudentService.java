package com.example.demo.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entiy.Student;
import com.example.demo.repository.StudentRepository;

@Service
public class StudentService {

    private final StudentRepository repository;

    public StudentService(StudentRepository repository) {
        this.repository = repository;
    }

    // Save one student
    public Student saveStudent(Student student) {
        return repository.save(student);
    }

    // Save multiple students
    public List<Student> saveStudents(List<Student> students) {
        return repository.saveAll(students);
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
    public Student updateStudent(Integer id, Student student) {
        Student existingStudent = getStudentById(id);

        existingStudent.setName(student.getName());
        existingStudent.setRollno(student.getRollno());
        existingStudent.setYear(student.getYear());
        existingStudent.setCourse(student.getCourse());
        existingStudent.setQualification(student.getQualification());
        existingStudent.setHalTickatno(student.getHalTickatno());

        return repository.save(existingStudent);
    }

    // Delete a student
    public void deleteStudent(Integer id) {
        Student existingStudent = getStudentById(id);
        repository.delete(existingStudent);
    }
}
