import React, { useEffect, useCallback, useRef } from "react";
import { createPortal } from "react-dom";
import { ChevronLeftIcon, ChevronRightIcon, XIcon } from "lucide-react";

/** Not IconButton: white on a dark backdrop in every theme. z-1 keeps it above the image on small screens. */
const BUTTON_CLASSES =
  "fixed z-1 flex cursor-pointer rounded-full border-0 bg-[rgb(255_255_255/0.12)] p-3 text-[white] outline-[white] hover:bg-[rgb(255_255_255/0.22)] focus-visible:outline-2";

const FOCUSABLE_ELEMENTS_SELECTOR =
  'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

function getFocusableElements(container: HTMLElement): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE_ELEMENTS_SELECTOR));
}

export interface ImagePreviewItem {
  url: string;
  alt: string;
  originalFilename?: string | null;
}

interface ImagePreviewProps {
  open: boolean;
  images: ImagePreviewItem[];
  currentIndex: number;
  onClose: () => void;
  onCurrentIndexChange: (index: number) => void;
}

function ImagePreview({
  open,
  images,
  currentIndex,
  onClose,
  onCurrentIndexChange,
}: ImagePreviewProps) {
  const dialogRef = useRef<HTMLDivElement>(null);
  const closeButtonRef = useRef<HTMLButtonElement>(null);
  const previouslyFocusedElementRef = useRef<HTMLElement | null>(null);
  const hasMultiple = images.length > 1;
  const safeIndex = images.length
    ? Math.min(Math.max(currentIndex, 0), images.length - 1)
    : 0;
  const currentImage = images[safeIndex] || null;

  const showPrevious = useCallback(() => {
    if (!hasMultiple) {
      return;
    }
    onCurrentIndexChange(safeIndex === 0 ? images.length - 1 : safeIndex - 1);
  }, [hasMultiple, images.length, onCurrentIndexChange, safeIndex]);

  const showNext = useCallback(() => {
    if (!hasMultiple) {
      return;
    }
    onCurrentIndexChange(safeIndex === images.length - 1 ? 0 : safeIndex + 1);
  }, [hasMultiple, images.length, onCurrentIndexChange, safeIndex]);

  const onCloseRef = useRef(onClose);
  const showPreviousRef = useRef(showPrevious);
  const showNextRef = useRef(showNext);
  onCloseRef.current = onClose;
  showPreviousRef.current = showPrevious;
  showNextRef.current = showNext;

  useEffect(() => {
    if (!open) {
      return undefined;
    }

    previouslyFocusedElementRef.current =
      document.activeElement instanceof HTMLElement ? document.activeElement : null;

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";

    const focusFrameId = requestAnimationFrame(() => {
      closeButtonRef.current?.focus();
    });

    const trapTabNavigation = (event: KeyboardEvent) => {
      const dialog = dialogRef.current;
      if (!dialog || event.key !== "Tab") {
        return;
      }

      const focusableElements = getFocusableElements(dialog);
      if (focusableElements.length === 0) {
        event.preventDefault();
        return;
      }

      const firstElement = focusableElements[0];
      const lastElement = focusableElements[focusableElements.length - 1];
      const activeElement = document.activeElement;
      const activeIsInDialog = activeElement instanceof Node && dialog.contains(activeElement);

      if (event.shiftKey) {
        if (!activeIsInDialog || activeElement === firstElement) {
          event.preventDefault();
          lastElement.focus();
        }
        return;
      }

      if (!activeIsInDialog || activeElement === lastElement) {
        event.preventDefault();
        firstElement.focus();
      }
    };

    const keepFocusInsideDialog = (event: FocusEvent) => {
      const dialog = dialogRef.current;
      const target = event.target;
      if (!dialog || !(target instanceof Node) || dialog.contains(target)) {
        return;
      }

      const focusableElements = getFocusableElements(dialog);
      focusableElements[0]?.focus();
    };

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        onCloseRef.current();
        return;
      }
      if (event.key === "ArrowLeft") {
        event.preventDefault();
        showPreviousRef.current();
        return;
      }
      if (event.key === "ArrowRight") {
        event.preventDefault();
        showNextRef.current();
        return;
      }

      trapTabNavigation(event);
    };

    window.addEventListener("keydown", handleKeyDown);
    document.addEventListener("focusin", keepFocusInsideDialog);
    return () => {
      cancelAnimationFrame(focusFrameId);
      document.body.style.overflow = previousOverflow;
      window.removeEventListener("keydown", handleKeyDown);
      document.removeEventListener("focusin", keepFocusInsideDialog);

      const elementToRestore = previouslyFocusedElementRef.current;
      if (elementToRestore && document.contains(elementToRestore)) {
        elementToRestore.focus();
      }
    };
  }, [open]);

  if (!open || !currentImage) {
    return null;
  }

  return createPortal(
    <div
      ref={dialogRef}
      className="image-preview-wrapper fixed inset-0 flex cursor-pointer items-center justify-center bg-[rgb(0_0_0/0.88)]"
      role="dialog"
      aria-modal="true"
      aria-label="Image preview"
      tabIndex={-1}
      onClick={onClose}
    >
      <button
        type="button"
        ref={closeButtonRef}
        className={`${BUTTON_CLASSES} top-4 right-4`}
        onClick={onClose}
        title="Close"
        aria-label="Close"
      >
        <XIcon />
      </button>

      {hasMultiple ? (
        <button
          type="button"
          className={`${BUTTON_CLASSES} top-1/2 left-4 -translate-y-1/2`}
          onClick={(event) => {
            event.stopPropagation();
            showPrevious();
          }}
          title="Previous image"
          aria-label="Previous image"
        >
          <ChevronLeftIcon size={35} />
        </button>
      ) : null}

      {hasMultiple ? (
        <button
          type="button"
          className={`${BUTTON_CLASSES} top-1/2 right-4 -translate-y-1/2`}
          onClick={(event) => {
            event.stopPropagation();
            showNext();
          }}
          title="Next image"
          aria-label="Next image"
        >
          <ChevronRightIcon size={35} />
        </button>
      ) : null}

      <div className="pointer-events-none flex max-h-[96vh] max-w-[min(96vw,1400px)] flex-col items-center gap-3 px-18 pt-14 pb-6 text-[white]">
        <img
          src={currentImage.url}
          alt={currentImage.alt}
          className="pointer-events-auto block max-h-[calc(96vh-100px)] max-w-full cursor-default rounded-lg object-contain select-none"
          onClick={(event) => event.stopPropagation()}
        />
        {currentImage.originalFilename ? (
          <p className="max-w-[min(90vw,800px)] truncate text-center text-sm opacity-92" title={currentImage.originalFilename}>
            {currentImage.originalFilename}
          </p>
        ) : null}
        {hasMultiple ? (
          <p className="text-xs/5 opacity-85">
            {safeIndex + 1} / {images.length}
          </p>
        ) : null}
      </div>
    </div>,
    document.body,
  );
}

export default ImagePreview;
