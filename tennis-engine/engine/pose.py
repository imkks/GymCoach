import cv2
import numpy as np


class RTMLibPose:
    '''RTMW whole-body via rtmlib (ONNX). Returns COCO-17 body keypoints for every person.'''
    def __init__(self, mode='balanced', device='cuda'):
        from rtmlib import Wholebody
        self.model = Wholebody(to_openpose=False, mode=mode,
                               backend='onnxruntime', device=device)

    def __call__(self, frame):
        kpts, scores = self.model(frame)
        if kpts is None or len(kpts) == 0:
            return np.zeros((0, 17, 2)), np.zeros((0, 17))
        return np.asarray(kpts)[:, :17, :2], np.asarray(scores)[:, :17]


MODEL_URL = ('https://storage.googleapis.com/mediapipe-models/pose_landmarker/'
             'pose_landmarker_%s/float16/latest/pose_landmarker_%s.task')


class MediaPipePose:
    '''Single-person CPU backend. Maps the 33 MediaPipe landmarks to COCO-17.

    Uses the classic mp.solutions.pose API when the installed mediapipe has it (0.10.21 and
    older; its model ships inside the pip package). Newer releases removed it, so the backend
    falls back to the Tasks PoseLandmarker, which downloads its model file once (needs internet).
    Pin `mediapipe==0.10.21` for the simplest setup.'''
    MAP = [0, 2, 5, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28]

    def __init__(self, complexity=2, force_tasks=False, model_path=None):
        import mediapipe as mp
        self.mp, self.n = mp, 0
        self.legacy = hasattr(mp, 'solutions') and not force_tasks
        if self.legacy:
            self.pose = mp.solutions.pose.Pose(static_image_mode=False, model_complexity=complexity,
                                               min_detection_confidence=0.5, min_tracking_confidence=0.5)
        else:
            from mediapipe.tasks import python as mp_python
            from mediapipe.tasks.python import vision
            path = model_path or self._download('heavy' if complexity >= 2 else 'full')
            opts = vision.PoseLandmarkerOptions(
                base_options=mp_python.BaseOptions(model_asset_path=path),
                running_mode=vision.RunningMode.VIDEO, num_poses=1)
            self.pose = vision.PoseLandmarker.create_from_options(opts)

    @staticmethod
    def _download(size):
        import os
        import urllib.request
        path = os.path.join(os.path.expanduser('~'), '.cache', 'pose_landmarker_%s.task' % size)
        if not os.path.exists(path):
            os.makedirs(os.path.dirname(path), exist_ok=True)
            try:
                urllib.request.urlretrieve(MODEL_URL % (size, size), path)
            except Exception as e:
                raise RuntimeError('Could not download the MediaPipe pose model (%s). Install '
                                   'mediapipe==0.10.21 or pass model_path=.' % e)
        return path

    def __call__(self, frame):
        h, w = frame.shape[:2]
        rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
        if self.legacy:
            res = self.pose.process(rgb)
            lm = res.pose_landmarks.landmark if res.pose_landmarks else None
        else:
            img = self.mp.Image(image_format=self.mp.ImageFormat.SRGB, data=rgb)
            self.n += 1
            res = self.pose.detect_for_video(img, self.n * 33)
            lm = res.pose_landmarks[0] if res.pose_landmarks else None
        if lm is None:
            return np.zeros((0, 17, 2)), np.zeros((0, 17))
        xy = np.array([[lm[i].x * w, lm[i].y * h] for i in self.MAP])[None]
        conf = np.array([lm[i].visibility for i in self.MAP])[None]
        return xy, conf
