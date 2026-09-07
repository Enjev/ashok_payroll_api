-- V2_093: Rename deduct_on_leave to deduct_on_present in master_food_deduction
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns 
        WHERE table_name = 'master_food_deduction' AND column_name = 'deduct_on_leave'
    ) THEN
        ALTER TABLE master_food_deduction RENAME COLUMN deduct_on_leave TO deduct_on_present;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns 
        WHERE table_name = 'master_food_deduction' AND column_name = 'deduct_on_present'
    ) THEN
        ALTER TABLE master_food_deduction ALTER COLUMN deduct_on_present SET DEFAULT 1;
    END IF;
END $$;
