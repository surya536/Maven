package com.example.demo.entiy;

import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;

@Entity
@Table(name = "student")
public class Student {

    private Integer id;

    @NotBlank(message = "Student name is required")
    @Size(max = 100, message = "Student name must not exceed 100 characters")
    private String name;

    @Positive(message = "Roll number must be greater than zero")
    private long rollno;

    @NotBlank(message = "Qualification is required")
    @Size(max = 100, message = "Qualification must not exceed 100 characters")
    private String qualification;

    @NotBlank(message = "Course is required")
    @Size(max = 100, message = "Course must not exceed 100 characters")
    private String course;

    @Positive(message = "Year must be greater than zero")
    private int year;

    @Positive(message = "Hall ticket number must be greater than zero")
    private long hallTicketNo;

    public Student() {
    }

    public Student(Integer id, String name, String course, long rollno,
                   int year, long hallTicketNo, String qualification) {
        this.id = id;
        this.name = name;
        this.course = course;
        this.rollno = rollno;
        this.year = year;
        this.hallTicketNo = hallTicketNo;
        this.qualification = qualification;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getRollno() {
        return rollno;
    }

    public void setRollno(long rollno) {
        this.rollno = rollno;
    }

    public int getYear() {
        return year;
    }

    public void setYear(int year) {
        this.year = year;
    }

    public String getQualification() {
        return qualification;
    }

    public void setQualification(String qualification) {
        this.qualification = qualification;
    }

    public String getCourse() {
        return course;
    }

    public void setCourse(String course) {
        this.course = course;
    }

    public long getHalTickatno() {
        return hallTicketNo;
    }

    public void setHalTickatno(long hallTicketNo) {
        this.hallTicketNo = hallTicketNo;
    }

    @Override
    public String toString() {
        return "Student [id=" + id + ", name=" + name + ", rollno=" + rollno
                + ", qualification=" + qualification + ", course=" + course
                + ", year=" + year + ", hallTicketNo=" + hallTicketNo + "]";
    }
}
