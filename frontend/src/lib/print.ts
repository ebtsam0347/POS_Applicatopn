/**
 * Prints only the element marked with the matching sheet class (see pos.css):
 * 'report' → .report-sheet on A4, 'statement' → .statement-sheet, 'receipt' → .receipt-sheet.
 */
export function printSheet(kind: 'report' | 'statement' | 'receipt') {
  document.body.dataset.print = kind;
  const done = () => {
    delete document.body.dataset.print;
    window.removeEventListener('afterprint', done);
  };
  window.addEventListener('afterprint', done);
  window.print();
}
