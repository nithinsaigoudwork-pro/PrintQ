import { InputHTMLAttributes, useRef, useState } from 'react';
import { Eye, EyeOff } from 'lucide-react';

export type PasswordInputProps = Omit<InputHTMLAttributes<HTMLInputElement>, 'type'>;

/**
 * Reusable password input with an accessible Show/Hide toggle button.
 * Each instance manages its own visibility state independently and preserves
 * input focus and caret/selection position across toggles.
 */
export function PasswordInput({ className = '', ...props }: PasswordInputProps) {
  const [visible, setVisible] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  function handleToggle() {
    const input = inputRef.current;
    const selStart = input?.selectionStart ?? null;
    const selEnd = input?.selectionEnd ?? null;

    setVisible((prev) => !prev);

    requestAnimationFrame(() => {
      const el = inputRef.current;
      if (!el) return;
      el.focus({ preventScroll: true });
      if (selStart !== null && selEnd !== null) {
        try {
          el.setSelectionRange(selStart, selEnd);
        } catch {
          // ignore if input type transition does not support selection range
        }
      }
    });
  }

  return (
    <div className="relative">
      <input
        ref={inputRef}
        {...props}
        type={visible ? 'text' : 'password'}
        className={`w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] pl-3.5 pr-11 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26] ${className}`.trim()}
      />
      <button
        type="button"
        onMouseDown={(e) => e.preventDefault()}
        onClick={handleToggle}
        aria-label={visible ? 'Hide password' : 'Show password'}
        aria-pressed={visible}
        className="absolute inset-y-0 right-1.5 my-auto flex h-8 w-8 items-center justify-center rounded-full text-[#111312]/60 hover:text-[#111312] hover:bg-[#111312]/5 focus:outline-none focus:ring-2 focus:ring-[#143A26] transition"
      >
        {visible ? <EyeOff className="w-4 h-4" aria-hidden="true" /> : <Eye className="w-4 h-4" aria-hidden="true" />}
      </button>
    </div>
  );
}
