export type StockRow = {
  variantId: number; productId: number; articleCode: string; productName: string; size: string; colour: string;
  sku: string; barcode: string; price: number; qty: number; avgCost: number; value: number; reorderLevel: number; low: boolean;
};

export type DocLine = { lineNo: number; variantId: number; sku: string; label: string; qty: number; unitCost: number; total: number };

export type StockDoc = {
  id: number; number: string; kind: string; date: string; branchId: number; supplierId: number | null;
  supplierName: string | null; reference: string | null; notes: string | null; total: number; dueDate: string | null;
  journalEntryId: number | null; createdAt: string; createdBy: string; lines: DocLine[];
};

export type Movement = {
  occurredAt: string; movementType: string; docType: string; docId: number; docNo: string; qtyChange: number;
  unitCost: number; value: number; qtyAfter: number; createdBy: string;
};

export type CountLine = { variantId: number; sku: string; barcode: string; label: string; countedQty: number; systemQty: number; difference: number };

export type StockCount = {
  id: number; countNo: string; branchId: number; status: 'OPEN' | 'APPROVED' | 'CANCELLED'; notes: string | null;
  categoryId: number | null; adjustmentId: number | null; createdAt: string; createdBy: string;
  approvedAt: string | null; approvedBy: string | null; lines: CountLine[];
};

export type SupplierBalance = { supplierId: number; name: string; phone: string | null; balance: number };

export type Supplier = { id: number; name: string; active: boolean; paymentTermsDays: number };

export const MOVEMENT_LABEL: Record<string, string> = {
  OPENING: 'Opening stock', PURCHASE: 'Purchase', PURCHASE_RETURN: 'Returned to supplier', SALE: 'Sale',
  SALE_RETURN: 'Customer return', ADJUSTMENT: 'Adjustment', COUNT: 'Stock count', TRANSFER_OUT: 'Sent to branch',
  TRANSFER_IN: 'Received from branch',
};

export const ADJUSTMENT_LABEL: Record<string, string> = {
  OPENING: 'Opening stock', DAMAGE: 'Damaged / written off', CORRECTION: 'Correction', COUNT: 'Stock count',
};
