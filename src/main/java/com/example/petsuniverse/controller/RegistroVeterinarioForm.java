package com.example.petsuniverse.controller;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;
import com.example.petsuniverse.validation.MayorEdad;

/** Campos de alta de la cuenta y perfil profesional del veterinario. */
@Getter
@Setter
public class RegistroVeterinarioForm {
    private Integer idVeterinario;
    @NotBlank @Size(max = 45) private String nombre;
    @NotBlank @Size(max = 45) private String apellido;
    @NotNull @MayorEdad private LocalDate fechaNacimiento;
    @NotBlank @Size(max = 20) private String numDocumento;
    @NotBlank @Size(max = 10) private String numTelefono;
    @NotBlank @Email @Size(max = 45) private String email;
    private String clave;
    @NotNull private LocalDate fechaVencimientoClave;
    private Boolean estado = Boolean.TRUE;
    @NotNull private Integer tipoDocumentoId;
    @NotBlank @Size(max = 45) private String numLicencia;
    @NotNull private MultipartFile firmaPdf;
}
