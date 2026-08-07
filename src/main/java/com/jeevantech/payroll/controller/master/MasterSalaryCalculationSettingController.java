package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.service.master.MasterSalaryCalculationSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/master/salary-calculation-settings")
@RequiredArgsConstructor
public class MasterSalaryCalculationSettingController {

    private final MasterSalaryCalculationSettingService service;

    @GetMapping
    public ResponseEntity<Page<MasterSalaryCalculationSetting>> searchSettings(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        
        Sort sort = sortDir.equalsIgnoreCase(Sort.Direction.ASC.name()) ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();
        Pageable pageable = PageRequest.of(page, size, sort);
        
        return ResponseEntity.ok(service.searchSettings(search, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MasterSalaryCalculationSetting> getSettingById(@PathVariable Integer id) {
        return ResponseEntity.ok(service.getSettingById(id));
    }

    @PostMapping
    public ResponseEntity<MasterSalaryCalculationSetting> createSetting(@RequestBody MasterSalaryCalculationSetting setting) {
        return ResponseEntity.ok(service.createSetting(setting));
    }

    @PutMapping("/{id}")
    public ResponseEntity<MasterSalaryCalculationSetting> updateSetting(@PathVariable Integer id, @RequestBody MasterSalaryCalculationSetting setting) {
        return ResponseEntity.ok(service.updateSetting(id, setting));
    }
}
