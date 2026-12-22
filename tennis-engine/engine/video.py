import cv2
from .schema import VideoMeta


def probe(path):
    cap = cv2.VideoCapture(path)
    meta = VideoMeta(path, cap.get(cv2.CAP_PROP_FPS) or 30.0,
                     int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)),
                     int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT)),
                     int(cap.get(cv2.CAP_PROP_FRAME_COUNT)))
    cap.release()
    return meta


def iter_frames(path):
    cap = cv2.VideoCapture(path)
    t = 0
    while True:
        ok, frame = cap.read()
        if not ok:
            break
        yield t, frame
        t += 1
    cap.release()
