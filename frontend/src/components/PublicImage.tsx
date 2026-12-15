import { useState } from 'react';
import { ImageOff } from 'lucide-react';

interface PublicImageProps {
  filename: string;
  alt: string;
  label: string;
  className?: string;
}

/**
 * Loads an image from /public/images/<filename> (served at /images/<filename>).
 * If the file is missing, renders a clean labelled placeholder showing the expected path.
 */
export function PublicImage({ filename, alt, label, className = '' }: PublicImageProps) {
  const [missing, setMissing] = useState(false);

  if (missing) {
    return (
      <div
        role="img"
        aria-label={alt}
        className={`flex flex-col items-center justify-center gap-3 rounded-3xl border border-[#143A26]/15 bg-gradient-to-br from-[#EFECE6] to-[#E4E0D8] p-8 text-center ${className}`}
      >
        <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-[#143A26]/10 text-[#143A26]">
          <ImageOff className="h-5 w-5" />
        </div>
        <div className="space-y-1">
          <p className="text-sm font-semibold text-[#143A26]">{label}</p>
          <p className="font-mono text-xs text-[#111312]/60">/public/images/{filename}</p>
        </div>
      </div>
    );
  }

  return (
    <img
      src={`/images/${filename}`}
      alt={alt}
      loading="lazy"
      onError={() => setMissing(true)}
      className={`rounded-3xl object-cover border border-[#111312]/10 shadow-sm ${className}`}
    />
  );
}
