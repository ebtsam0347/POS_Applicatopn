import dayjs from 'dayjs';
import { useAuth } from '@/auth';
import { useBranding } from '@/lib/branding';
import { ShopMark } from './ShopMark';

/**
 * The top of a printed report: logo, shop name and contact on the left, the report's
 * title and period on the right, over a thin rule in the theme's accent.
 * `printOnly` hides it on screen (where the page header already says the same).
 */
export function ReportLetterhead({ title, period, printOnly }: { title: string; period?: string; printOnly?: boolean }) {
  const b = useBranding();
  const contact = [b.address, b.phone && `Ph ${b.phone}`, b.taxNo && `NTN ${b.taxNo}`].filter(Boolean).join(' · ');
  return (
    <div className={`letterhead${printOnly ? ' print-only' : ''}`}>
      {b.logo ? <img className="letterhead-logo" src={b.logo} alt="" /> : <ShopMark size={48} />}
      <div style={{ minWidth: 0 }}>
        <div className="letterhead-shop">{b.name}</div>
        {b.tagline && <div className="letterhead-sub" style={{ fontStyle: 'italic' }}>{b.tagline}</div>}
        {contact && <div className="letterhead-sub">{contact}</div>}
      </div>
      <div className="letterhead-title">
        <div className="t">{title}</div>
        {period && <div className="p">{period}</div>}
      </div>
    </div>
  );
}

/** Who printed the report and when, with the shop's website; for the bottom of a printed sheet. */
export function PrintFoot() {
  const { user } = useAuth();
  const b = useBranding();
  return (
    <div className="print-foot print-only">
      <span>Printed {dayjs().format('DD MMM YYYY, h:mm A')}{user?.fullName ? ` by ${user.fullName}` : ''}</span>
      <span>{b.website || b.name}</span>
    </div>
  );
}
