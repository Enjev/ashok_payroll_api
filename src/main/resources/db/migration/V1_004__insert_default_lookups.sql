-- Insert Default Master Data Lookups

-- Blood Groups
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('BLOOD', 'A+', true),
('BLOOD', 'A-', true),
('BLOOD', 'B+', true),
('BLOOD', 'B-', true),
('BLOOD', 'AB+', true),
('BLOOD', 'AB-', true),
('BLOOD', 'O+', true),
('BLOOD', 'O-', true);

-- Departments
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('DEPT', 'Human Resources', true),
('DEPT', 'Finance', true),
('DEPT', 'IT', true),
('DEPT', 'Operations', true),
('DEPT', 'Sales', true),
('DEPT', 'Marketing', true),
('DEPT', 'Administration', true);

-- Designations
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('DESG', 'CEO', true),
('DESG', 'CTO', true),
('DESG', 'CFO', true),
('DESG', 'Manager', true),
('DESG', 'Senior Manager', true),
('DESG', 'Team Lead', true),
('DESG', 'Senior Developer', true),
('DESG', 'Developer', true),
('DESG', 'Junior Developer', true),
('DESG', 'HR Executive', true),
('DESG', 'Finance Executive', true);

-- Qualifications
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('QUAL', 'B.Tech', true),
('QUAL', 'M.Tech', true),
('QUAL', 'BCA', true),
('QUAL', 'MCA', true),
('QUAL', 'B.Sc', true),
('QUAL', 'M.Sc', true),
('QUAL', 'MBA', true),
('QUAL', 'B.Com', true),
('QUAL', 'M.Com', true),
('QUAL', 'BA', true),
('QUAL', 'MA', true),
('QUAL', 'PhD', true);

-- Academic Departments
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('EDU_DEPT', 'Computer Science', true),
('EDU_DEPT', 'Electronics', true),
('EDU_DEPT', 'Mechanical', true),
('EDU_DEPT', 'Civil', true),
('EDU_DEPT', 'Electrical', true),
('EDU_DEPT', 'Information Technology', true),
('EDU_DEPT', 'Commerce', true),
('EDU_DEPT', 'Business Administration', true),
('EDU_DEPT', 'Arts', true);

-- Nationalities
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('NATION', 'Indian', true),
('NATION', 'American', true),
('NATION', 'British', true),
('NATION', 'Canadian', true),
('NATION', 'Australian', true);

-- Mother Tongues
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('LANG', 'Hindi', true),
('LANG', 'English', true),
('LANG', 'Tamil', true),
('LANG', 'Telugu', true),
('LANG', 'Malayalam', true),
('LANG', 'Kannada', true),
('LANG', 'Bengali', true),
('LANG', 'Marathi', true);

-- Handicap Categories
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('HANDICAP', 'Visual Impairment', true),
('HANDICAP', 'Hearing Impairment', true),
('HANDICAP', 'Locomotor Disability', true),
('HANDICAP', 'Speech and Language Disability', true);

-- Relation Types
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('RELATION', 'Spouse', true),
('RELATION', 'Father', true),
('RELATION', 'Mother', true),
('RELATION', 'Son', true),
('RELATION', 'Daughter', true),
('RELATION', 'Brother', true),
('RELATION', 'Sister', true);

-- KYC Types
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('KYC', 'Aadhaar', true),
('KYC', 'PAN', true),
('KYC', 'Passport', true),
('KYC', 'Driving License', true),
('KYC', 'Voter ID', true);



-- Divisions
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('DIVISION', 'Corporate', true),
('DIVISION', 'Regional', true),
('DIVISION', 'Branch', true);

-- Companies (for experience)
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('COMPANY', 'TCS', true),
('COMPANY', 'Infosys', true),
('COMPANY', 'Wipro', true),
('COMPANY', 'Cognizant', true),
('COMPANY', 'Accenture', true),
('COMPANY', 'HCL', true),
('COMPANY', 'Tech Mahindra', true);

-- Sample Geographical Data
INSERT INTO master_geo_tree (geo_id, parent_geo_id, node_name, node_type) VALUES
(1, NULL, 'India', 'COUNTRY'),
(2, 1, 'Tamil Nadu', 'STATE'),
(3, 1, 'Karnataka', 'STATE'),
(4, 1, 'Maharashtra', 'STATE'),
(5, 1, 'Delhi', 'STATE'),
(6, 1, 'Gujarat', 'STATE'),
(7, 1, 'Rajasthan', 'STATE'),
(8, 1, 'West Bengal', 'STATE'),
(9, 1, 'Uttar Pradesh', 'STATE'),
(10, 1, 'Telangana', 'STATE'),
(11, 2, 'Chennai', 'DISTRICT'),
(12, 2, 'Coimbatore', 'DISTRICT'),
(13, 2, 'Madurai', 'DISTRICT'),
(14, 3, 'Bangalore Urban', 'DISTRICT'),
(15, 3, 'Mysore', 'DISTRICT'),
(16, 4, 'Mumbai', 'DISTRICT'),
(17, 4, 'Pune', 'DISTRICT'),
(18, 4, 'Nagpur', 'DISTRICT'),
(19, 5, 'New Delhi', 'DISTRICT'),
(20, 5, 'South Delhi', 'DISTRICT'),
(21, 6, 'Ahmedabad', 'DISTRICT'),
(22, 6, 'Surat', 'DISTRICT'),
(23, 8, 'Kolkata', 'DISTRICT'),
(24, 9, 'Lucknow', 'DISTRICT'),
(25, 9, 'Noida', 'DISTRICT'),
(26, 10, 'Hyderabad', 'DISTRICT');

-- Sample Education Tree
INSERT INTO master_edu_tree (edu_node_id, parent_node_id, node_name, node_type) VALUES
(1, NULL, 'Anna University', 'UNIVERSITY'),
(2, NULL, 'Bangalore University', 'UNIVERSITY'),
(3, NULL, 'Mumbai University', 'UNIVERSITY'),
(4, NULL, 'Delhi University', 'UNIVERSITY'),
(5, NULL, 'IIT Mumbai', 'UNIVERSITY'),
(6, NULL, 'IIT Delhi', 'UNIVERSITY'),
(7, NULL, 'IIT Bangalore', 'UNIVERSITY'),
(8, NULL, 'IIT Madras', 'UNIVERSITY'),
(9, NULL, 'BITS Pilani', 'UNIVERSITY'),
(10, NULL, 'VTU', 'UNIVERSITY'),
(11, 1, 'College of Engineering Guindy', 'INSTITUTION'),
(12, 1, 'PSG College of Technology', 'INSTITUTION'),
(13, 1, 'SSN College of Engineering', 'INSTITUTION'),
(14, 2, 'BMS College of Engineering', 'INSTITUTION'),
(15, 2, 'RV College of Engineering', 'INSTITUTION'),
(16, 3, 'VJTI', 'INSTITUTION'),
(17, 3, 'DJ Sanghvi', 'INSTITUTION'),
(18, 4, 'St. Stephens College', 'INSTITUTION'),
(19, 4, 'Hindu College', 'INSTITUTION'),
(20, 10, 'PES University', 'INSTITUTION'),
(21, 10, 'MS Ramaiah Institute of Technology', 'INSTITUTION');

-- Marital Status
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('MARITAL', 'Single', true),
('MARITAL', 'Married', true),
('MARITAL', 'Divorced', true),
('MARITAL', 'Widowed', true);

-- Gender
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('GENDER', 'Male', true),
('GENDER', 'Female', true),
('GENDER', 'Other', true);


-- Account Type
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('ACC_TYPE', 'Savings', true),
('ACC_TYPE', 'Current', true),
('ACC_TYPE', 'Salary', true);

-- Grade/Class
INSERT INTO master_common_lookup (category_code, lookup_value, is_active) VALUES
('GRADE', 'First Class with Distinction', true),
('GRADE', 'First Class', true),
('GRADE', 'Second Class', true),
('GRADE', 'Third Class', true),
('GRADE', 'Pass', true);

-- Sample Bank Registry
INSERT INTO master_fin_registry (bank_name, branch_name, ifsc_code) VALUES
('State Bank of India', 'T Nagar Chennai', 'SBIN0001234'),
('State Bank of India', 'Anna Nagar Chennai', 'SBIN0001235'),
('HDFC Bank', 'Anna Nagar Chennai', 'HDFC0001234'),
('HDFC Bank', 'T Nagar Chennai', 'HDFC0001235'),
('HDFC Bank', 'Mumbai Main', 'HDFC0001236'),
('ICICI Bank', 'Indiranagar Bangalore', 'ICIC0001234'),
('ICICI Bank', 'Koramangala Bangalore', 'ICIC0001235'),
('Axis Bank', 'Koramangala Bangalore', 'UTIB0001234'),
('Axis Bank', 'Whitefield Bangalore', 'UTIB0001235'),
('Punjab National Bank', 'Andheri Mumbai', 'PUNB0012340'),
('Bank of Baroda', 'Connaught Place Delhi', 'BARB0012340'),
('Canara Bank', 'MG Road Bangalore', 'CNRB0001234'),
('Union Bank of India', 'Fort Mumbai', 'UBIN0001234'),
('IDBI Bank', 'Nehru Place Delhi', 'IBKL0001234'),
('Yes Bank', 'Bandra Mumbai', 'YESB0001234');

