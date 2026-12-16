package org.firstinspires.ftc.teamcode;

import com.acmerobotics.dashboard.FtcDashboard;
import com.acmerobotics.dashboard.config.Config;
import com.acmerobotics.dashboard.telemetry.MultipleTelemetry;
import com.qualcomm.robotcore.eventloop.opmode.LinearOpMode;
import com.qualcomm.robotcore.eventloop.opmode.TeleOp;
import com.qualcomm.robotcore.hardware.Servo;
import com.qualcomm.robotcore.util.ElapsedTime;
import com.qualcomm.robotcore.util.Range;

import java.util.Locale;

/**
 * TeleOp OpMode that controls "IntakeLiftLeft" and "IntakeLiftRight" servos in unison.
 * Gamepad 1 Left Bumper drops the intake and Right Bumper lifts the intake.
 */
@Config
@TeleOp(name = "Intake Lift Control", group = "TeleOp")
public class IntakeLiftOpMode extends LinearOpMode {

    // Servo travel speed in servo position units per second (0.075 to 1.0 full range)
    public static double SERVO_SPEED = 2;

    // Default start position if no valid cached position exists
    public static double DEFAULT_START_POSITION = 0.075;

    // Soft travel limits for both servos
    public static double MIN_POSITION = 0.075;
    public static double MAX_POSITION = 1.0;

    // Set true when IntakeLiftLeft and IntakeLiftRight are mounted facing opposite directions
    public static boolean REVERSE_RIGHT_SERVO = true;

    // Flip if right bumper drops instead of lifting
    public static boolean INVERT_LIFT_DIRECTION = true;

    private Servo intakeLiftLeft;
    private Servo intakeLiftRight;

    private double liftPosition;
    private final ElapsedTime loopTimer = new ElapsedTime();

    @Override
    public void runOpMode() {
        telemetry = new MultipleTelemetry(telemetry, FtcDashboard.getInstance().getTelemetry());

        intakeLiftLeft = hardwareMap.get(Servo.class, "IntakeLiftLeft");
        intakeLiftRight = hardwareMap.get(Servo.class, "IntakeLiftRight");

        updateServoDirections();

        // Read current commanded positions reported by the servo controller
        double initialLeft = intakeLiftLeft.getPosition();
        double initialRight = intakeLiftRight.getPosition();

        boolean leftValid = isValidPosition(initialLeft);
        boolean rightValid = isValidPosition(initialRight);

        if (leftValid) {
            liftPosition = initialLeft;
        } else if (rightValid) {
            liftPosition = initialRight;
        } else {
            liftPosition = DEFAULT_START_POSITION;
        }

        liftPosition = Range.clip(liftPosition, MIN_POSITION, MAX_POSITION);

        // Send initial position command so servos hold immediately during Init
        intakeLiftLeft.setPosition(liftPosition);
        intakeLiftRight.setPosition(liftPosition);

        telemetry.addData("Status", "Initialized - Press Start");
        telemetry.addData("Lift Position", String.format(Locale.US, "%.3f", liftPosition));
        telemetry.addData("Init IntakeLiftLeft", leftValid
                ? String.format(Locale.US, "%.3f", initialLeft)
                : "Unset");
        telemetry.addData("Init IntakeLiftRight", rightValid
                ? String.format(Locale.US, "%.3f", initialRight)
                : "Unset");
        telemetry.addData("Controls", "Gamepad1 LB = Drop | RB = Lift");
        telemetry.update();

        waitForStart();
        loopTimer.reset();

        if (isStopRequested()) {
            return;
        }

        // Re-command position immediately upon start
        intakeLiftLeft.setPosition(liftPosition);
        intakeLiftRight.setPosition(liftPosition);

        while (opModeIsActive()) {
            // Dynamically update hardware directions in case settings were changed via FTC Dashboard
            updateServoDirections();

            double elapsedSeconds = loopTimer.seconds();
            loopTimer.reset();
            double dt = (elapsedSeconds <= 0.0 || elapsedSeconds > 0.1) ? 0.02 : elapsedSeconds;

            boolean dropPressed = gamepad1.left_bumper;
            boolean liftPressed = gamepad1.right_bumper;

            String action = "HOLDING";

            if (liftPressed && !dropPressed) {
                action = "LIFTING";
                liftPosition += Math.abs(SERVO_SPEED) * dt;
            } else if (dropPressed && !liftPressed) {
                action = "DROPPING";
                liftPosition -= Math.abs(SERVO_SPEED) * dt;
            }

            // Enforce travel limits
            if (liftPosition >= MAX_POSITION && action.equals("LIFTING")) {
                action = "AT MAX LIMIT";
            } else if (liftPosition <= MIN_POSITION && action.equals("DROPPING")) {
                action = "AT MIN LIMIT";
            }

            liftPosition = Range.clip(liftPosition, MIN_POSITION, MAX_POSITION);

            // Command hardware every loop iteration
            intakeLiftLeft.setPosition(liftPosition);
            intakeLiftRight.setPosition(liftPosition);

            telemetry.addData("Action", action);
            telemetry.addData("Lift Position", String.format(Locale.US, "%.3f", liftPosition));
            telemetry.addData("IntakeLiftLeft Pos", String.format(Locale.US, "%.3f", intakeLiftLeft.getPosition()));
            telemetry.addData("IntakeLiftRight Pos", String.format(Locale.US, "%.3f", intakeLiftRight.getPosition()));
            telemetry.addData("Controls", "Gamepad1 LB = Drop | RB = Lift");
            telemetry.update();
        }
    }

    private void updateServoDirections() {
        Servo.Direction leftDir = INVERT_LIFT_DIRECTION ? Servo.Direction.REVERSE : Servo.Direction.FORWARD;
        Servo.Direction rightDir = (REVERSE_RIGHT_SERVO ^ INVERT_LIFT_DIRECTION) ? Servo.Direction.REVERSE : Servo.Direction.FORWARD;

        intakeLiftLeft.setDirection(leftDir);
        intakeLiftRight.setDirection(rightDir);
    }

    private boolean isValidPosition(double position) {
        return !Double.isNaN(position) && position >= 0.0 && position <= 1.0;
    }
}
