-- 黑貓宅配：綠界回傳的託運單號（BookingNote），顧客可以到黑貓網站查件。超商的物流單沒有這個值
ALTER TABLE shipments ADD COLUMN booking_note VARCHAR(50);
